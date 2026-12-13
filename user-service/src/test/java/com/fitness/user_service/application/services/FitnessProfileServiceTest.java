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
import com.fitness.user_service.domain.models.BodyMetricLog;
import com.fitness.user_service.domain.models.FitnessLevel;
import com.fitness.user_service.domain.models.FitnessProfile;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;
import com.fitness.user_service.domain.models.User;
import com.fitness.user_service.infrastructure.repositories.BodyMetricLogRepository;
import com.fitness.user_service.infrastructure.repositories.FitnessProfileRepository;
import com.fitness.user_service.infrastructure.repositories.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FitnessProfileServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-06-15T10:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    private final UserRepository userRepository = mock(UserRepository.class);
    private final FitnessProfileRepository fitnessProfileRepository = mock(FitnessProfileRepository.class);
    private final BodyMetricLogRepository bodyMetricLogRepository = mock(BodyMetricLogRepository.class);
    private final FitnessProfileService service = new FitnessProfileService(
            userRepository,
            fitnessProfileRepository,
            bodyMetricLogRepository,
            FIXED_CLOCK
    );

    @Test
    void upsertComputesBmiCategoriesBmrByGenderTdeeAndCaloriesCorrectly() {
        User user = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(user));
        when(fitnessProfileRepository.findByUserId("user-1")).thenReturn(Optional.empty());
        when(fitnessProfileRepository.save(any(FitnessProfile.class))).thenAnswer(inv -> {
            FitnessProfile saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("fp-1");
            }
            return saved;
        });

        FitnessProfileRequest maleNormal = profileRequest(
                175.0, 70.0, LocalDate.of(1996, 6, 15),
                Gender.MALE, FitnessLevel.MODERATE, PrimaryGoal.LOSE_WEIGHT
        );
        FitnessProfileResponse maleRes = service.upsertMyFitnessProfile("kc-1", maleNormal).data();
        assertEquals(30, maleRes.age());
        assertEquals(22.86, maleRes.bmi());
        assertEquals("NORMAL", maleRes.bmiCategory());
        assertEquals(1648.75, maleRes.bmr());
        assertEquals(2555.56, maleRes.tdee());
        assertEquals(2055.56, maleRes.recommendedDailyCalories());

        FitnessProfileRequest femaleUnderweightFloor = profileRequest(
                180.0, 55.0, LocalDate.of(1966, 6, 15),
                Gender.FEMALE, FitnessLevel.SEDENTARY, PrimaryGoal.LOSE_WEIGHT
        );
        FitnessProfileResponse femaleRes = service.upsertMyFitnessProfile("kc-1", femaleUnderweightFloor).data();
        assertEquals(60, femaleRes.age());
        assertEquals(16.98, femaleRes.bmi());
        assertEquals("UNDERWEIGHT", femaleRes.bmiCategory());
        assertEquals(1214.0, femaleRes.bmr());
        assertEquals(1456.8, femaleRes.tdee());
        assertEquals(1200.0, femaleRes.recommendedDailyCalories());

        FitnessProfileRequest verySmallFemaleFloor = profileRequest(
                155.0, 45.0, LocalDate.of(1966, 6, 15),
                Gender.FEMALE, FitnessLevel.SEDENTARY, PrimaryGoal.LOSE_WEIGHT
        );
        FitnessProfileResponse flooredRes = service.upsertMyFitnessProfile("kc-1", verySmallFemaleFloor).data();
        assertEquals(957.75, flooredRes.bmr());
        assertEquals(1149.3, flooredRes.tdee());
        assertEquals(1200.0, flooredRes.recommendedDailyCalories());

        FitnessProfileRequest otherOverweight = profileRequest(
                175.0, 82.0, LocalDate.of(1996, 6, 15),
                Gender.OTHER, FitnessLevel.ACTIVE, PrimaryGoal.GAIN_MUSCLE
        );
        FitnessProfileResponse otherRes = service.upsertMyFitnessProfile("kc-1", otherOverweight).data();
        assertEquals(26.78, otherRes.bmi());
        assertEquals("OVERWEIGHT", otherRes.bmiCategory());
        assertEquals(1685.75, otherRes.bmr());
        assertEquals(2907.92, otherRes.tdee());
        assertEquals(3207.92, otherRes.recommendedDailyCalories());

        FitnessProfileRequest obeseMaintain = profileRequest(
                170.0, 95.0, LocalDate.of(1996, 6, 15),
                Gender.MALE, FitnessLevel.VERY_ACTIVE, PrimaryGoal.MAINTAIN
        );
        FitnessProfileResponse obeseRes = service.upsertMyFitnessProfile("kc-1", obeseMaintain).data();
        assertEquals(32.87, obeseRes.bmi());
        assertEquals("OBESE", obeseRes.bmiCategory());
        assertEquals(1867.5, obeseRes.bmr());
        assertEquals(3548.25, obeseRes.tdee());
        assertEquals(3548.25, obeseRes.recommendedDailyCalories());
    }

    @Test
    void upsertPreservesIdAndCreatedAtWhileRefreshingUpdatedAt() {
        User user = user("user-1", "kc-1");
        LocalDateTime originalCreatedAt = LocalDateTime.of(2026, 1, 10, 8, 0);
        FitnessProfile existing = new FitnessProfile();
        existing.setId("fp-existing");
        existing.setUserId("user-1");
        existing.setCreatedAt(originalCreatedAt);
        existing.setUpdatedAt(LocalDateTime.of(2026, 2, 1, 9, 0));

        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(user));
        when(fitnessProfileRepository.findByUserId("user-1")).thenReturn(Optional.of(existing));
        when(fitnessProfileRepository.save(any(FitnessProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        FitnessProfileRequest request = profileRequest(
                175.0, 72.0, LocalDate.of(1996, 6, 15),
                Gender.MALE, FitnessLevel.LIGHT, PrimaryGoal.GENERAL_FITNESS
        );
        ApiResponse<FitnessProfileResponse> response = service.upsertMyFitnessProfile("kc-1", request);

        assertTrue(response.success());
        assertEquals("fp-existing", response.data().id());
        assertEquals("user-1", response.data().userId());
        assertEquals(originalCreatedAt, response.data().createdAt());
        assertEquals(LocalDateTime.now(FIXED_CLOCK), response.data().updatedAt());
        assertEquals(response.data().tdee(), response.data().recommendedDailyCalories());
    }

    @Test
    void resolvesUserByBothKeycloakIdAndLocalUserIdIncludingInternalEndpoint() {
        User user = user("local-uuid", "kc-uuid");
        FitnessProfile profile = new FitnessProfile();
        profile.setId("fp-1");
        profile.setUserId("local-uuid");
        profile.setHeightCm(180.0);
        profile.setWeightKg(75.0);
        profile.setDateOfBirth(LocalDate.of(1996, 6, 15));
        profile.setGender(Gender.MALE);
        profile.setFitnessLevel(FitnessLevel.MODERATE);
        profile.setPrimaryGoal(PrimaryGoal.IMPROVE_ENDURANCE);
        profile.setWeeklyAvailabilityDays(4);

        when(userRepository.findByKeycloakId("kc-uuid")).thenReturn(Optional.of(user));
        when(userRepository.findByKeycloakId("local-uuid")).thenReturn(Optional.empty());
        when(userRepository.findById("local-uuid")).thenReturn(Optional.of(user));
        when(fitnessProfileRepository.findByUserId("local-uuid")).thenReturn(Optional.of(profile));

        ApiResponse<FitnessProfileResponse> byKeycloak = service.getMyFitnessProfile("kc-uuid");
        ApiResponse<FitnessProfileResponse> byLocalInternal = service.getFitnessProfileForInternal("local-uuid");

        assertTrue(byKeycloak.success());
        assertTrue(byLocalInternal.success());
        assertEquals("local-uuid", byKeycloak.data().userId());
        assertEquals("local-uuid", byLocalInternal.data().userId());
    }

    @Test
    void preDbValidationRejectsBadInputsWithoutTouchingRepositories() {
        assertThrows(IllegalArgumentException.class, () -> service.getMyFitnessProfile("   "));
        assertThrows(IllegalArgumentException.class, () -> service.getFitnessProfileForInternal(null));
        assertThrows(IllegalArgumentException.class, () -> service.getBodyMetrics("  ", null, null));
        assertThrows(IllegalArgumentException.class, () -> service.deleteBodyMetric("user-1", " "));

        FitnessProfileRequest tooYoung = profileRequest(
                160.0, 50.0, TODAY.minusYears(12),
                Gender.MALE, FitnessLevel.MODERATE, PrimaryGoal.MAINTAIN
        );
        assertThrows(IllegalArgumentException.class, () -> service.upsertMyFitnessProfile("kc-1", tooYoung));

        FitnessProfileRequest tooOld = profileRequest(
                160.0, 50.0, TODAY.minusYears(121),
                Gender.MALE, FitnessLevel.MODERATE, PrimaryGoal.MAINTAIN
        );
        assertThrows(IllegalArgumentException.class, () -> service.upsertMyFitnessProfile("kc-1", tooOld));

        assertThrows(IllegalArgumentException.class, () ->
                service.getBodyMetrics("kc-1", LocalDate.of(2026, 6, 20), LocalDate.of(2026, 6, 10))
        );

        BodyMetricLogRequest futureLog = new BodyMetricLogRequest();
        futureLog.setWeightKg(70.0);
        futureLog.setRecordedDate(TODAY.plusDays(1));
        assertThrows(IllegalArgumentException.class, () -> service.logBodyMetric("kc-1", futureLog));

        verifyNoInteractions(userRepository, fitnessProfileRepository, bodyMetricLogRepository);
    }

    @Test
    void missingUserAndMissingProfileThrowNotFoundExceptions() {
        when(userRepository.findByKeycloakId("missing-user")).thenReturn(Optional.empty());
        when(userRepository.findById("missing-user")).thenReturn(Optional.empty());
        assertThrows(UserNotFoundException.class, () -> service.getMyFitnessProfile("missing-user"));

        User user = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(user));
        when(fitnessProfileRepository.findByUserId("user-1")).thenReturn(Optional.empty());
        assertThrows(FitnessProfileNotFoundException.class, () -> service.getMyFitnessProfile("kc-1"));
    }

    @Test
    void logBodyMetricDefaultsRecordedDateToTodayTrimsNoteAndHandlesOptionalBmi() {
        User user = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(user));
        when(bodyMetricLogRepository.save(any(BodyMetricLog.class))).thenAnswer(inv -> {
            BodyMetricLog saved = inv.getArgument(0);
            saved.setId("log-1");
            return saved;
        });

        FitnessProfile profile = new FitnessProfile();
        profile.setUserId("user-1");
        profile.setHeightCm(175.0);
        when(fitnessProfileRepository.findByUserId("user-1"))
                .thenReturn(Optional.of(profile))
                .thenReturn(Optional.empty());

        BodyMetricLogRequest withProfileReq = new BodyMetricLogRequest();
        withProfileReq.setWeightKg(70.0);
        withProfileReq.setNote("  Morning weigh-in  ");

        ApiResponse<BodyMetricLogResponse> withProfileRes = service.logBodyMetric("kc-1", withProfileReq);
        assertTrue(withProfileRes.success());
        assertEquals(TODAY, withProfileRes.data().recordedDate());
        assertEquals("Morning weigh-in", withProfileRes.data().note());
        assertEquals(22.86, withProfileRes.data().bmi());
        assertEquals(LocalDateTime.now(FIXED_CLOCK), withProfileRes.data().createdAt());

        BodyMetricLogRequest withoutProfileReq = new BodyMetricLogRequest();
        withoutProfileReq.setWeightKg(71.0);
        withoutProfileReq.setNote("   ");
        withoutProfileReq.setRecordedDate(TODAY.minusDays(2));

        ApiResponse<BodyMetricLogResponse> withoutProfileRes = service.logBodyMetric("kc-1", withoutProfileReq);
        assertNull(withoutProfileRes.data().bmi());
        assertNull(withoutProfileRes.data().note());
        assertEquals(TODAY.minusDays(2), withoutProfileRes.data().recordedDate());
    }

    @Test
    void getBodyMetricsSupportsAllFourFilterCombinationsAndEmptyListWithoutNPlusOne() {
        User user = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(user));

        FitnessProfile profile = new FitnessProfile();
        profile.setUserId("user-1");
        profile.setHeightCm(180.0);
        when(fitnessProfileRepository.findByUserId("user-1")).thenReturn(Optional.of(profile));

        BodyMetricLog log1 = bodyMetricLog("l1", "user-1", 72.0, TODAY);
        BodyMetricLog log2 = bodyMetricLog("l2", "user-1", 73.0, TODAY.minusDays(5));

        LocalDate from = TODAY.minusDays(7);
        LocalDate to = TODAY;

        when(bodyMetricLogRepository.findByUserIdOrderByRecordedDateDescCreatedAtDesc("user-1"))
                .thenReturn(List.of());
        when(bodyMetricLogRepository.findByUserIdAndRecordedDateBetweenOrderByRecordedDateDescCreatedAtDesc(
                "user-1", from, to)).thenReturn(List.of(log1, log2));
        when(bodyMetricLogRepository.findByUserIdAndRecordedDateGreaterThanEqualOrderByRecordedDateDescCreatedAtDesc(
                "user-1", from)).thenReturn(List.of(log1));
        when(bodyMetricLogRepository.findByUserIdAndRecordedDateLessThanEqualOrderByRecordedDateDescCreatedAtDesc(
                "user-1", to)).thenReturn(List.of(log2));

        ApiResponse<List<BodyMetricLogResponse>> emptyRes = service.getBodyMetrics("kc-1", null, null);
        assertTrue(emptyRes.success());
        assertTrue(emptyRes.data().isEmpty());

        ApiResponse<List<BodyMetricLogResponse>> betweenRes = service.getBodyMetrics("kc-1", from, to);
        assertEquals(2, betweenRes.data().size());
        assertEquals(22.22, betweenRes.data().get(0).bmi());

        assertEquals(1, service.getBodyMetrics("kc-1", from, null).data().size());
        assertEquals(1, service.getBodyMetrics("kc-1", null, to).data().size());

        verify(fitnessProfileRepository, times(4)).findByUserId("user-1");
    }

    @Test
    void deleteBodyMetricEnforcesOwnershipAndNotFound() {
        User owner = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(owner));

        when(bodyMetricLogRepository.findById("missing-log")).thenReturn(Optional.empty());
        assertThrows(BodyMetricLogNotFoundException.class, () -> service.deleteBodyMetric("kc-1", "missing-log"));

        BodyMetricLog foreignLog = bodyMetricLog("log-foreign", "user-2", 80.0, TODAY);
        when(bodyMetricLogRepository.findById("log-foreign")).thenReturn(Optional.of(foreignLog));
        assertThrows(BodyMetricAccessDeniedException.class, () -> service.deleteBodyMetric("kc-1", "log-foreign"));
        verify(bodyMetricLogRepository, never()).delete(any());

        BodyMetricLog ownedLog = bodyMetricLog("log-owned", "user-1", 70.0, TODAY);
        when(bodyMetricLogRepository.findById("log-owned")).thenReturn(Optional.of(ownedLog));
        ApiResponse<Void> deleted = service.deleteBodyMetric("kc-1", "log-owned");
        assertTrue(deleted.success());
        verify(bodyMetricLogRepository).delete(ownedLog);
    }

    @Test
    void exactHealthBoundariesInternalBlankUserIdAndOptionalBodyMetricsRoundTrip() {
        IllegalArgumentException blankInternal = assertThrows(
                IllegalArgumentException.class, () -> service.getFitnessProfileForInternal("   "));
        assertEquals("User ID is required", blankInternal.getMessage());

        // Exact age boundaries: 12 rejected, 13 & 120 accepted
        assertThrows(IllegalArgumentException.class, () -> service.upsertMyFitnessProfile(
                "kc-1", profileRequest(170.0, 60.0, TODAY.minusYears(13).plusDays(1), Gender.MALE, FitnessLevel.MODERATE, PrimaryGoal.MAINTAIN)));
        verifyNoInteractions(userRepository, fitnessProfileRepository, bodyMetricLogRepository);

        User owner = user("user-1", "kc-1");
        when(userRepository.findByKeycloakId("kc-1")).thenReturn(Optional.of(owner));
        when(fitnessProfileRepository.findByUserId("user-1")).thenReturn(Optional.empty());
        when(fitnessProfileRepository.save(any(FitnessProfile.class))).thenAnswer(inv -> {
            FitnessProfile p = inv.getArgument(0);
            p.setId("fp-boundary");
            return p;
        });

        // BMI exact cutoffs: 18.50 (100cm -> 18.5kg), 25.00 (200cm -> 100kg), 30.00 (200cm -> 120kg)
        FitnessProfileRequest at185 = profileRequest(100.0, 18.5, TODAY.minusYears(13), Gender.FEMALE, FitnessLevel.SEDENTARY, PrimaryGoal.LOSE_WEIGHT);
        at185.setTargetWeightKg(null);
        FitnessProfileResponse r185 = service.upsertMyFitnessProfile("kc-1", at185).data();
        assertEquals(18.5, r185.bmi());
        assertEquals("NORMAL", r185.bmiCategory());
        assertEquals(13, r185.age());
        assertEquals(1200.0, r185.recommendedDailyCalories()); // floor enforced
        assertNull(r185.targetWeightKg());

        FitnessProfileResponse r250 = service.upsertMyFitnessProfile("kc-1",
                profileRequest(200.0, 100.0, TODAY.minusYears(120), Gender.OTHER, FitnessLevel.ACTIVE, PrimaryGoal.MAINTAIN)).data();
        assertEquals(25.0, r250.bmi());
        assertEquals("OVERWEIGHT", r250.bmiCategory());
        assertEquals(120, r250.age());

        FitnessProfileResponse r300 = service.upsertMyFitnessProfile("kc-1",
                profileRequest(200.0, 120.0, TODAY.minusYears(30), Gender.MALE, FitnessLevel.VERY_ACTIVE, PrimaryGoal.GAIN_MUSCLE)).data();
        assertEquals(30.0, r300.bmi());
        assertEquals("OBESE", r300.bmiCategory());

        // Optional BodyMetricLog fields round-trip + recordedDate == TODAY
        BodyMetricLogRequest metricReq = new BodyMetricLogRequest();
        metricReq.setWeightKg(72.5);
        metricReq.setBodyFatPercentage(15.2);
        metricReq.setMuscleMassKg(36.0);
        metricReq.setWaistCm(80.0);
        metricReq.setChestCm(100.0);
        metricReq.setHipCm(95.0);
        metricReq.setRecordedDate(TODAY);
        metricReq.setNote("  full check-in  ");
        when(bodyMetricLogRepository.save(any(BodyMetricLog.class))).thenAnswer(inv -> {
            BodyMetricLog saved = inv.getArgument(0);
            saved.setId("log-full");
            return saved;
        });

        BodyMetricLogResponse logged = service.logBodyMetric("kc-1", metricReq).data();
        assertEquals(15.2, logged.bodyFatPercentage());
        assertEquals(36.0, logged.muscleMassKg());
        assertEquals(80.0, logged.waistCm());
        assertEquals(100.0, logged.chestCm());
        assertEquals(95.0, logged.hipCm());
        assertEquals("full check-in", logged.note());
        assertEquals(TODAY, logged.recordedDate());
    }

    private static User user(String id, String keycloakId) {
        User user = new User();
        user.setId(id);
        user.setKeycloakId(keycloakId);
        user.setEmail(id + "@example.com");
        user.setPassword("encoded");
        return user;
    }

    private static FitnessProfileRequest profileRequest(
            double heightCm,
            double weightKg,
            LocalDate dob,
            Gender gender,
            FitnessLevel fitnessLevel,
            PrimaryGoal primaryGoal
    ) {
        FitnessProfileRequest req = new FitnessProfileRequest();
        req.setHeightCm(heightCm);
        req.setWeightKg(weightKg);
        req.setTargetWeightKg(weightKg - 2.0);
        req.setDateOfBirth(dob);
        req.setGender(gender);
        req.setFitnessLevel(fitnessLevel);
        req.setPrimaryGoal(primaryGoal);
        req.setWeeklyAvailabilityDays(4);
        return req;
    }

    private static BodyMetricLog bodyMetricLog(String id, String userId, double weightKg, LocalDate date) {
        BodyMetricLog log = new BodyMetricLog();
        log.setId(id);
        log.setUserId(userId);
        log.setWeightKg(weightKg);
        log.setRecordedDate(date);
        log.setCreatedAt(LocalDateTime.now(FIXED_CLOCK));
        return log;
    }
}
