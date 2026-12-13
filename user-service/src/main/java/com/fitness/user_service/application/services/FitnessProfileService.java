package com.fitness.user_service.application.services;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogRequest;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogResponse;
import com.fitness.user_service.application.dto.fitness.FitnessProfileRequest;
import com.fitness.user_service.application.dto.fitness.FitnessProfileResponse;
import com.fitness.user_service.application.exceptions.BodyMetricAccessDeniedException;
import com.fitness.user_service.application.exceptions.BodyMetricLogNotFoundException;
import com.fitness.user_service.application.exceptions.FitnessProfileNotFoundException;
import com.fitness.user_service.application.exceptions.UserNotFoundException;
import com.fitness.user_service.application.interfaces.FitnessProfileInterface;
import com.fitness.user_service.domain.models.BodyMetricLog;
import com.fitness.user_service.domain.models.FitnessProfile;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;
import com.fitness.user_service.domain.models.User;
import com.fitness.user_service.infrastructure.repositories.BodyMetricLogRepository;
import com.fitness.user_service.infrastructure.repositories.FitnessProfileRepository;
import com.fitness.user_service.infrastructure.repositories.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;

@Service
public class FitnessProfileService implements FitnessProfileInterface {

    private static final int MIN_AGE = 13;
    private static final int MAX_AGE = 120;
    private static final double MIN_LOSE_WEIGHT_CALORIES = 1200.0;

    private final UserRepository userRepository;
    private final FitnessProfileRepository fitnessProfileRepository;
    private final BodyMetricLogRepository bodyMetricLogRepository;
    private final Clock clock;

    @Autowired
    public FitnessProfileService(
            UserRepository userRepository,
            FitnessProfileRepository fitnessProfileRepository,
            BodyMetricLogRepository bodyMetricLogRepository
    ) {
        this(userRepository, fitnessProfileRepository, bodyMetricLogRepository, Clock.systemUTC());
    }

    public FitnessProfileService(
            UserRepository userRepository,
            FitnessProfileRepository fitnessProfileRepository,
            BodyMetricLogRepository bodyMetricLogRepository,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.fitnessProfileRepository = fitnessProfileRepository;
        this.bodyMetricLogRepository = bodyMetricLogRepository;
        this.clock = clock;
    }

    @Override
    public ApiResponse<FitnessProfileResponse> getMyFitnessProfile(String userIdentifier) {
        String identifier = requireUserIdentifier(userIdentifier);
        User user = resolveUser(identifier);
        FitnessProfile profile = fitnessProfileRepository.findByUserId(user.getId())
                .orElseThrow(FitnessProfileNotFoundException::new);
        return ApiResponse.success(toProfileResponse(profile));
    }

    @Override
    @Transactional
    public ApiResponse<FitnessProfileResponse> upsertMyFitnessProfile(
            String userIdentifier,
            FitnessProfileRequest request
    ) {
        String identifier = requireUserIdentifier(userIdentifier);
        if (request == null) {
            throw new IllegalArgumentException("Fitness profile request is required");
        }
        validateAge(request.getDateOfBirth());

        User user = resolveUser(identifier);
        LocalDateTime now = LocalDateTime.now(clock);

        FitnessProfile profile = fitnessProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    FitnessProfile created = new FitnessProfile();
                    created.setUserId(user.getId());
                    created.setCreatedAt(now);
                    return created;
                });

        if (profile.getCreatedAt() == null) {
            profile.setCreatedAt(now);
        }
        profile.setHeightCm(request.getHeightCm());
        profile.setWeightKg(request.getWeightKg());
        profile.setTargetWeightKg(request.getTargetWeightKg());
        profile.setDateOfBirth(request.getDateOfBirth());
        profile.setGender(request.getGender());
        profile.setFitnessLevel(request.getFitnessLevel());
        profile.setPrimaryGoal(request.getPrimaryGoal());
        profile.setWeeklyAvailabilityDays(request.getWeeklyAvailabilityDays());
        profile.setUpdatedAt(now);

        FitnessProfile saved = fitnessProfileRepository.save(profile);
        return ApiResponse.success("Fitness profile saved successfully", toProfileResponse(saved));
    }

    @Override
    public ApiResponse<FitnessProfileResponse> getFitnessProfileForInternal(String userIdentifier) {
        String identifier = requireUserIdentifier(userIdentifier, "User ID is required");
        User user = resolveUser(identifier);
        FitnessProfile profile = fitnessProfileRepository.findByUserId(user.getId())
                .orElseThrow(FitnessProfileNotFoundException::new);
        return ApiResponse.success("Fitness profile found", toProfileResponse(profile));
    }

    @Override
    @Transactional
    public ApiResponse<BodyMetricLogResponse> logBodyMetric(String userIdentifier, BodyMetricLogRequest request) {
        String identifier = requireUserIdentifier(userIdentifier);
        if (request == null) {
            throw new IllegalArgumentException("Body metric request is required");
        }

        LocalDate today = LocalDate.now(clock);
        LocalDate recordedDate = request.getRecordedDate() != null ? request.getRecordedDate() : today;
        if (recordedDate.isAfter(today)) {
            throw new IllegalArgumentException("Recorded date cannot be in the future");
        }

        User user = resolveUser(identifier);
        LocalDateTime now = LocalDateTime.now(clock);

        BodyMetricLog log = new BodyMetricLog();
        log.setUserId(user.getId());
        log.setWeightKg(request.getWeightKg());
        log.setBodyFatPercentage(request.getBodyFatPercentage());
        log.setMuscleMassKg(request.getMuscleMassKg());
        log.setWaistCm(request.getWaistCm());
        log.setChestCm(request.getChestCm());
        log.setHipCm(request.getHipCm());
        log.setNote(normalizeNote(request.getNote()));
        log.setRecordedDate(recordedDate);
        log.setCreatedAt(now);

        BodyMetricLog saved = bodyMetricLogRepository.save(log);
        Double heightCm = fitnessProfileRepository.findByUserId(user.getId())
                .map(FitnessProfile::getHeightCm)
                .orElse(null);

        return ApiResponse.success("Body metric logged successfully", toBodyMetricResponse(saved, heightCm));
    }

    @Override
    public ApiResponse<List<BodyMetricLogResponse>> getBodyMetrics(
            String userIdentifier,
            LocalDate from,
            LocalDate to
    ) {
        String identifier = requireUserIdentifier(userIdentifier);
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from date must not be after to date");
        }

        User user = resolveUser(identifier);
        Double heightCm = fitnessProfileRepository.findByUserId(user.getId())
                .map(FitnessProfile::getHeightCm)
                .orElse(null);

        List<BodyMetricLog> logs;
        if (from != null && to != null) {
            logs = bodyMetricLogRepository
                    .findByUserIdAndRecordedDateBetweenOrderByRecordedDateDescCreatedAtDesc(user.getId(), from, to);
        } else if (from != null) {
            logs = bodyMetricLogRepository
                    .findByUserIdAndRecordedDateGreaterThanEqualOrderByRecordedDateDescCreatedAtDesc(user.getId(), from);
        } else if (to != null) {
            logs = bodyMetricLogRepository
                    .findByUserIdAndRecordedDateLessThanEqualOrderByRecordedDateDescCreatedAtDesc(user.getId(), to);
        } else {
            logs = bodyMetricLogRepository.findByUserIdOrderByRecordedDateDescCreatedAtDesc(user.getId());
        }

        List<BodyMetricLogResponse> responses = logs.stream()
                .map(log -> toBodyMetricResponse(log, heightCm))
                .toList();
        return ApiResponse.success(responses);
    }

    @Override
    @Transactional
    public ApiResponse<Void> deleteBodyMetric(String userIdentifier, String logId) {
        String identifier = requireUserIdentifier(userIdentifier);
        if (logId == null || logId.isBlank()) {
            throw new IllegalArgumentException("Body metric log ID is required");
        }

        User user = resolveUser(identifier);
        BodyMetricLog log = bodyMetricLogRepository.findById(logId.trim())
                .orElseThrow(BodyMetricLogNotFoundException::new);

        if (!user.getId().equals(log.getUserId())) {
            throw new BodyMetricAccessDeniedException();
        }

        bodyMetricLogRepository.delete(log);
        return ApiResponse.success("Body metric log deleted successfully", null);
    }

    private User resolveUser(String trimmedIdentifier) {
        return userRepository.findByKeycloakId(trimmedIdentifier)
                .or(() -> userRepository.findById(trimmedIdentifier))
                .orElseThrow(UserNotFoundException::new);
    }

    private String requireUserIdentifier(String userIdentifier) {
        return requireUserIdentifier(userIdentifier, "X-User-ID header is required");
    }

    private String requireUserIdentifier(String userIdentifier, String errorMessage) {
        if (userIdentifier == null || userIdentifier.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return userIdentifier.trim();
    }

    private int validateAge(LocalDate dateOfBirth) {
        if (dateOfBirth == null) {
            throw new IllegalArgumentException("Date of birth is required");
        }
        int age = Period.between(dateOfBirth, LocalDate.now(clock)).getYears();
        if (age < MIN_AGE || age > MAX_AGE) {
            throw new IllegalArgumentException("User age must be between 13 and 120 years");
        }
        return age;
    }

    private FitnessProfileResponse toProfileResponse(FitnessProfile profile) {
        int age = Period.between(profile.getDateOfBirth(), LocalDate.now(clock)).getYears();
        double bmi = calculateBmi(profile.getWeightKg(), profile.getHeightCm());
        String bmiCategory = resolveBmiCategory(bmi);
        double bmr = calculateBmr(profile.getWeightKg(), profile.getHeightCm(), age, profile.getGender());
        double tdee = round2(bmr * profile.getFitnessLevel().getActivityMultiplier());
        double recommendedDailyCalories = calculateRecommendedCalories(tdee, profile.getPrimaryGoal());

        return new FitnessProfileResponse(
                profile.getId(),
                profile.getUserId(),
                profile.getHeightCm(),
                profile.getWeightKg(),
                profile.getTargetWeightKg(),
                profile.getDateOfBirth(),
                age,
                profile.getGender(),
                profile.getFitnessLevel(),
                profile.getPrimaryGoal(),
                profile.getWeeklyAvailabilityDays(),
                bmi,
                bmiCategory,
                bmr,
                tdee,
                recommendedDailyCalories,
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }

    private BodyMetricLogResponse toBodyMetricResponse(BodyMetricLog log, Double heightCm) {
        Double bmi = heightCm != null ? calculateBmi(log.getWeightKg(), heightCm) : null;
        return new BodyMetricLogResponse(
                log.getId(),
                log.getUserId(),
                log.getWeightKg(),
                log.getBodyFatPercentage(),
                log.getMuscleMassKg(),
                log.getWaistCm(),
                log.getChestCm(),
                log.getHipCm(),
                bmi,
                log.getNote(),
                log.getRecordedDate(),
                log.getCreatedAt()
        );
    }

    private static double calculateBmi(double weightKg, double heightCm) {
        double heightM = heightCm / 100.0;
        return round2(weightKg / (heightM * heightM));
    }

    private static String resolveBmiCategory(double bmi) {
        if (bmi < 18.5) {
            return "UNDERWEIGHT";
        }
        if (bmi < 25.0) {
            return "NORMAL";
        }
        if (bmi < 30.0) {
            return "OVERWEIGHT";
        }
        return "OBESE";
    }

    private static double calculateBmr(double weightKg, double heightCm, int age, Gender gender) {
        double base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * age;
        double offset = switch (gender) {
            case MALE -> 5.0;
            case FEMALE -> -161.0;
            case OTHER -> -78.0;
        };
        return round2(base + offset);
    }

    private static double calculateRecommendedCalories(double tdee, PrimaryGoal primaryGoal) {
        return switch (primaryGoal) {
            case LOSE_WEIGHT -> Math.max(MIN_LOSE_WEIGHT_CALORIES, round2(tdee - 500.0));
            case GAIN_MUSCLE -> round2(tdee + 300.0);
            case MAINTAIN, IMPROVE_ENDURANCE, GENERAL_FITNESS -> tdee;
        };
    }

    private static String normalizeNote(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        return note.trim();
    }

    private static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
