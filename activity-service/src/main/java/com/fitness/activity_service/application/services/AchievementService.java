package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.achievement.AchievementsResponse;
import com.fitness.activity_service.application.dto.achievement.BadgeMilestoneResponse;
import com.fitness.activity_service.application.dto.achievement.UnlockedBadgeResponse;
import com.fitness.activity_service.application.interfaces.AchievementInterface;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.UserAchievement;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.activity_service.infrastructure.repositories.UserAchievementRepository;
import com.fitness.common.api.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
@Slf4j
public class AchievementService implements AchievementInterface {

    private final UserAchievementRepository userAchievementRepository;
    private final ActivityRepository activityRepository;
    private final Clock clock;

    @Autowired
    public AchievementService(
            UserAchievementRepository userAchievementRepository,
            ActivityRepository activityRepository
    ) {
        this(userAchievementRepository, activityRepository, Clock.systemUTC());
    }

    public AchievementService(
            UserAchievementRepository userAchievementRepository,
            ActivityRepository activityRepository,
            Clock clock
    ) {
        this.userAchievementRepository = userAchievementRepository;
        this.activityRepository = activityRepository;
        this.clock = clock;
    }

    @Override
    public List<UserAchievement> evaluateAndAward(String userId, Activity triggerActivity) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        String trimmedUserId = userId.trim();

        List<UserAchievement> existingAchievements =
                userAchievementRepository.findByUserIdOrderByUnlockedAtDesc(trimmedUserId);
        Set<BadgeCode> alreadyUnlocked = EnumSet.noneOf(BadgeCode.class);
        if (existingAchievements != null) {
            for (UserAchievement achievement : existingAchievements) {
                if (achievement != null && achievement.getBadgeCode() != null) {
                    alreadyUnlocked.add(achievement.getBadgeCode());
                }
            }
        }

        List<Activity> activities = mergeActivities(
                activityRepository.findByUserIdOrderByStartTimeDesc(trimmedUserId),
                triggerActivity
        );
        LifetimeStats stats = computeLifetimeStats(activities, ZoneOffset.UTC);

        LocalDateTime now = LocalDateTime.now(clock);
        List<UserAchievement> awarded = new ArrayList<>();
        for (BadgeCode badge : BadgeCode.values()) {
            if (alreadyUnlocked.contains(badge)
                    || userAchievementRepository.existsByUserIdAndBadgeCode(trimmedUserId, badge)) {
                continue;
            }
            int currentMetric = metricValueForBadge(badge, stats);
            if (currentMetric < badge.getThreshold()) {
                continue;
            }

            UserAchievement candidate = UserAchievement.builder()
                    .userId(trimmedUserId)
                    .badgeCode(badge)
                    .triggerActivityId(triggerActivity != null ? triggerActivity.getId() : null)
                    .unlockedAt(now)
                    .build();

            try {
                UserAchievement saved = userAchievementRepository.save(candidate);
                awarded.add(saved != null ? saved : candidate);
                alreadyUnlocked.add(badge);
            } catch (DuplicateKeyException ex) {
                log.debug("Badge {} already unlocked concurrently for user {}", badge, trimmedUserId);
            }
        }

        return awarded;
    }

    @Override
    public ApiResponse<AchievementsResponse> getAchievements(String userId, String timezone) {
        String trimmedUserId = requireUserId(userId);
        ZoneId zoneId = resolveZoneId(timezone);

        List<UserAchievement> existingAchievements =
                userAchievementRepository.findByUserIdOrderByUnlockedAtDesc(trimmedUserId);
        List<Activity> rawActivities = activityRepository.findByUserIdOrderByStartTimeDesc(trimmedUserId);
        List<Activity> activities = rawActivities == null ? List.of() : rawActivities;

        LifetimeStats stats = computeLifetimeStats(activities, zoneId);

        Map<BadgeCode, UnlockedBadgeResponse> unlockedByCode = new EnumMap<>(BadgeCode.class);
        if (existingAchievements != null) {
            for (UserAchievement achievement : existingAchievements) {
                if (achievement == null || achievement.getBadgeCode() == null) {
                    continue;
                }
                BadgeCode code = achievement.getBadgeCode();
                unlockedByCode.putIfAbsent(code, new UnlockedBadgeResponse(
                        code,
                        code.getTitle(),
                        code.getDescription(),
                        code.getCategory(),
                        code.getThreshold(),
                        achievement.getUnlockedAt(),
                        achievement.getTriggerActivityId()
                ));
            }
        }

        List<UnlockedBadgeResponse> unlocked = unlockedByCode.values().stream()
                .sorted(Comparator.comparing(
                                UnlockedBadgeResponse::unlockedAt,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparingInt(item -> item.code().ordinal()))
                .toList();

        List<BadgeMilestoneResponse> inProgress = new ArrayList<>();
        for (BadgeCode badge : BadgeCode.values()) {
            if (unlockedByCode.containsKey(badge)) {
                continue;
            }
            int currentValue = metricValueForBadge(badge, stats);
            int targetValue = badge.getThreshold();
            double progressPercent = Math.min(100.0, round2(currentValue * 100.0 / targetValue));
            inProgress.add(new BadgeMilestoneResponse(
                    badge,
                    badge.getTitle(),
                    badge.getDescription(),
                    badge.getCategory(),
                    currentValue,
                    targetValue,
                    progressPercent
            ));
        }

        return ApiResponse.success(new AchievementsResponse(
                unlocked.size(),
                BadgeCode.values().length,
                unlocked,
                inProgress
        ));
    }

    private List<Activity> mergeActivities(List<Activity> storedActivities, Activity triggerActivity) {
        List<Activity> merged = new ArrayList<>();
        if (storedActivities != null) {
            for (Activity activity : storedActivities) {
                if (activity != null) {
                    merged.add(activity);
                }
            }
        }
        if (triggerActivity == null) {
            return merged;
        }

        String triggerId = triggerActivity.getId();
        boolean alreadyIncluded = merged.stream().anyMatch(existing ->
                triggerId != null ? triggerId.equals(existing.getId()) : existing == triggerActivity);
        if (!alreadyIncluded) {
            merged.add(triggerActivity);
        }
        return merged;
    }

    private LifetimeStats computeLifetimeStats(List<Activity> activities, ZoneId zoneId) {
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        long totalSessions = 0L;
        long totalCalories = 0L;
        long totalDurationMinutes = 0L;
        Set<ActivityType> distinctTypes = EnumSet.noneOf(ActivityType.class);
        TreeSet<LocalDate> activeDates = new TreeSet<>();

        for (Activity activity : activities) {
            if (activity == null) {
                continue;
            }
            totalSessions++;
            totalCalories += activity.getCaloriesBurned() != null ? Math.max(0, activity.getCaloriesBurned()) : 0;
            totalDurationMinutes += activity.getDuration() != null ? Math.max(0, activity.getDuration()) : 0;
            if (activity.getType() != null) {
                distinctTypes.add(activity.getType());
            }
            LocalDateTime effectiveTime = activity.getStartTime() != null
                    ? activity.getStartTime()
                    : activity.getCreatedAt();
            if (effectiveTime != null) {
                LocalDate activityDate = effectiveTime.atOffset(ZoneOffset.UTC)
                        .atZoneSameInstant(zoneId)
                        .toLocalDate();
                if (!activityDate.isAfter(today)) {
                    activeDates.add(activityDate);
                }
            }
        }

        int longestStreak = computeLongestStreak(activeDates);
        return new LifetimeStats(
                clampToInt(totalSessions),
                longestStreak,
                clampToInt(totalCalories),
                clampToInt(totalDurationMinutes),
                distinctTypes.size()
        );
    }

    private int computeLongestStreak(TreeSet<LocalDate> activeDates) {
        int longest = 0;
        int running = 0;
        LocalDate previous = null;
        for (LocalDate date : activeDates) {
            if (previous != null && date.equals(previous.plusDays(1))) {
                running++;
            } else {
                running = 1;
            }
            if (running > longest) {
                longest = running;
            }
            previous = date;
        }
        return longest;
    }

    private int metricValueForBadge(BadgeCode badge, LifetimeStats stats) {
        return switch (badge.getCategory()) {
            case "SESSIONS" -> stats.totalSessions();
            case "STREAK" -> stats.longestStreak();
            case "CALORIES" -> stats.totalCalories();
            case "DURATION" -> stats.totalDurationMinutes();
            case "VARIETY" -> stats.distinctActivityTypes();
            default -> 0;
        };
    }

    private int clampToInt(long value) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, value));
    }

    private String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        return userId.trim();
    }

    private ZoneId resolveZoneId(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid timezone: " + timezone);
        }
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private record LifetimeStats(
            int totalSessions,
            int longestStreak,
            int totalCalories,
            int totalDurationMinutes,
            int distinctActivityTypes
    ) {
    }
}
