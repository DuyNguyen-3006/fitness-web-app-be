package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.achievement.AchievementsResponse;
import com.fitness.activity_service.application.dto.achievement.BadgeMilestoneResponse;
import com.fitness.activity_service.application.dto.achievement.UnlockedBadgeResponse;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.UserAchievement;
import com.fitness.activity_service.domain.models.WorkoutGoal;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.activity_service.infrastructure.repositories.UserAchievementRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.index.CompoundIndex;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AchievementServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-06-15T12:00:00Z");

    private AchievementService createService(
            UserAchievementRepository achievementRepository,
            ActivityRepository activityRepository,
            Instant instant
    ) {
        return new AchievementService(
                achievementRepository,
                activityRepository,
                Clock.fixed(instant, ZoneOffset.UTC)
        );
    }

    @Test
    void evaluateAndAwardUnlocksQualifiedBadgesAcrossAllCategories() {
        UserAchievementRepository achievementRepository = mock(UserAchievementRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        AchievementService service = createService(achievementRepository, activityRepository, FIXED_INSTANT);

        Activity day1 = Activity.builder()
                .id("a1").userId("user-1").type(ActivityType.RUNNING)
                .duration(200).caloriesBurned(400)
                .startTime(LocalDateTime.of(2026, 6, 13, 8, 0)).build();
        Activity day2 = Activity.builder()
                .id("a2").userId("user-1").type(ActivityType.CYCLING)
                .duration(220).caloriesBurned(450)
                .startTime(LocalDateTime.of(2026, 6, 14, 8, 0)).build();
        Activity day3Trigger = Activity.builder()
                .id("a3").userId("user-1").type(ActivityType.SWIMMING)
                .duration(180).caloriesBurned(200)
                .startTime(LocalDateTime.of(2026, 6, 15, 8, 0)).build();

        when(achievementRepository.findByUserIdOrderByUnlockedAtDesc("user-1")).thenReturn(List.of());
        // Simulate triggerActivity not yet included in query or already included (service handles both)
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(day2, day1));
        when(achievementRepository.existsByUserIdAndBadgeCode(any(), any())).thenReturn(false);
        when(achievementRepository.save(any(UserAchievement.class))).thenAnswer(inv -> {
            UserAchievement ua = inv.getArgument(0);
            ua.setId("ua-" + ua.getBadgeCode().name());
            return ua;
        });

        List<UserAchievement> awarded = service.evaluateAndAward(" user-1 ", day3Trigger);

        Set<BadgeCode> awardedCodes = awarded.stream()
                .map(UserAchievement::getBadgeCode)
                .collect(Collectors.toSet());
        assertEquals(
                Set.of(
                        BadgeCode.FIRST_WORKOUT,
                        BadgeCode.STREAK_3,
                        BadgeCode.CALORIES_1000,
                        BadgeCode.DURATION_600,
                        BadgeCode.VARIETY_3
                ),
                awardedCodes
        );
        assertTrue(awarded.stream().allMatch(ua -> "a3".equals(ua.getTriggerActivityId())));
        assertTrue(awarded.stream().allMatch(ua -> LocalDateTime.of(2026, 6, 15, 12, 0).equals(ua.getUnlockedAt())));
    }

    @Test
    void evaluateAndAwardIsIdempotentAndHandlesConcurrentDuplicateKey() {
        UserAchievementRepository achievementRepository = mock(UserAchievementRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        AchievementService service = createService(achievementRepository, activityRepository, FIXED_INSTANT);

        Activity activity = Activity.builder()
                .id("a1").userId("user-1").type(ActivityType.RUNNING)
                .duration(30).caloriesBurned(250)
                .startTime(LocalDateTime.of(2026, 6, 15, 8, 0)).build();

        UserAchievement existingFirst = UserAchievement.builder()
                .id("ua-1").userId("user-1").badgeCode(BadgeCode.FIRST_WORKOUT)
                .triggerActivityId("a1").unlockedAt(LocalDateTime.of(2026, 6, 15, 8, 5)).build();

        // First call: alreadyUnlocked empty, save succeeds
        when(achievementRepository.findByUserIdOrderByUnlockedAtDesc("user-1"))
                .thenReturn(List.of())
                .thenReturn(List.of(existingFirst));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(activity));
        when(achievementRepository.existsByUserIdAndBadgeCode("user-1", BadgeCode.FIRST_WORKOUT))
                .thenReturn(false);
        when(achievementRepository.save(any(UserAchievement.class))).thenAnswer(inv -> inv.getArgument(0));

        List<UserAchievement> firstRun = service.evaluateAndAward("user-1", activity);
        assertEquals(1, firstRun.size());
        assertEquals(BadgeCode.FIRST_WORKOUT, firstRun.get(0).getBadgeCode());

        // Second call: alreadyUnlocked contains FIRST_WORKOUT -> no duplicate save
        List<UserAchievement> secondRun = service.evaluateAndAward("user-1", activity);
        assertTrue(secondRun.isEmpty());
        verify(achievementRepository, times(1)).save(any(UserAchievement.class));

        // Concurrent race: not in findByUserId, exists false, but save throws DuplicateKeyException
        when(achievementRepository.findByUserIdOrderByUnlockedAtDesc("user-race")).thenReturn(List.of());
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-race")).thenReturn(List.of(activity));
        when(achievementRepository.existsByUserIdAndBadgeCode("user-race", BadgeCode.FIRST_WORKOUT))
                .thenReturn(false);
        when(achievementRepository.save(any(UserAchievement.class)))
                .thenThrow(new DuplicateKeyException("duplicate"));

        List<UserAchievement> raceRun = service.evaluateAndAward("user-race", activity);
        assertTrue(raceRun.isEmpty());

        // Blank userId short-circuits cleanly
        assertTrue(service.evaluateAndAward("  ", activity).isEmpty());
        verify(activityRepository, never()).findByUserIdOrderByStartTimeDesc("  ");
    }

    @Test
    void getAchievementsReturnsSortedUnlockedAndAccurateInProgressMilestones() {
        UserAchievementRepository achievementRepository = mock(UserAchievementRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        AchievementService service = createService(achievementRepository, activityRepository, FIXED_INSTANT);

        UserAchievement olderUnlock = UserAchievement.builder()
                .id("ua-1").userId("user-1").badgeCode(BadgeCode.FIRST_WORKOUT)
                .triggerActivityId("a1").unlockedAt(LocalDateTime.of(2026, 6, 13, 9, 0)).build();
        UserAchievement newerUnlock = UserAchievement.builder()
                .id("ua-2").userId("user-1").badgeCode(BadgeCode.STREAK_3)
                .triggerActivityId("a3").unlockedAt(LocalDateTime.of(2026, 6, 15, 9, 0)).build();

        Activity a1 = Activity.builder().id("a1").userId("user-1").type(ActivityType.RUNNING)
                .duration(120).caloriesBurned(500).startTime(LocalDateTime.of(2026, 6, 13, 8, 0)).build();
        Activity a2 = Activity.builder().id("a2").userId("user-1").type(ActivityType.YOGA)
                .duration(60).caloriesBurned(200).startTime(LocalDateTime.of(2026, 6, 14, 8, 0)).build();
        Activity a3 = Activity.builder().id("a3").userId("user-1").type(ActivityType.RUNNING)
                .duration(120).caloriesBurned(200).startTime(LocalDateTime.of(2026, 6, 15, 8, 0)).build();

        when(achievementRepository.findByUserIdOrderByUnlockedAtDesc("user-1"))
                .thenReturn(List.of(olderUnlock, newerUnlock));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(a3, a2, a1));

        ApiResponse<AchievementsResponse> result = service.getAchievements(" user-1 ", "UTC");
        assertTrue(result.success());
        AchievementsResponse data = result.data();
        assertEquals(2, data.unlockedCount());
        assertEquals(10, data.totalBadges());
        assertEquals(
                List.of(BadgeCode.STREAK_3, BadgeCode.FIRST_WORKOUT),
                data.unlocked().stream().map(UnlockedBadgeResponse::code).toList()
        );
        assertEquals(8, data.inProgress().size());

        BadgeMilestoneResponse workouts10 = data.inProgress().stream()
                .filter(b -> b.code() == BadgeCode.WORKOUTS_10)
                .findFirst()
                .orElseThrow();
        assertEquals(3, workouts10.currentValue());
        assertEquals(10, workouts10.targetValue());
        assertEquals(30.0, workouts10.progressPercent());

        BadgeMilestoneResponse calories1000 = data.inProgress().stream()
                .filter(b -> b.code() == BadgeCode.CALORIES_1000)
                .findFirst()
                .orElseThrow();
        assertEquals(900, calories1000.currentValue());
        assertEquals(1000, calories1000.targetValue());
        assertEquals(90.0, calories1000.progressPercent());

        BadgeMilestoneResponse duration600 = data.inProgress().stream()
                .filter(b -> b.code() == BadgeCode.DURATION_600)
                .findFirst()
                .orElseThrow();
        assertEquals(300, duration600.currentValue());
        assertEquals(50.0, duration600.progressPercent());

        BadgeMilestoneResponse variety3 = data.inProgress().stream()
                .filter(b -> b.code() == BadgeCode.VARIETY_3)
                .findFirst()
                .orElseThrow();
        assertEquals(2, variety3.currentValue());
        assertEquals(66.67, variety3.progressPercent());
    }

    @Test
    void getAchievementsHandlesEmptyUserAndValidatesInputsBeforeDb() {
        UserAchievementRepository achievementRepository = mock(UserAchievementRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        AchievementService service = createService(achievementRepository, activityRepository, FIXED_INSTANT);

        assertThrows(IllegalArgumentException.class, () -> service.getAchievements(" ", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getAchievements("user-1", "Bad/Zone"));
        verifyNoInteractions(achievementRepository, activityRepository);

        when(achievementRepository.findByUserIdOrderByUnlockedAtDesc("empty-user")).thenReturn(List.of());
        when(activityRepository.findByUserIdOrderByStartTimeDesc("empty-user")).thenReturn(List.of());

        AchievementsResponse empty = service.getAchievements("empty-user", null).data();
        assertEquals(0, empty.unlockedCount());
        assertEquals(10, empty.totalBadges());
        assertTrue(empty.unlocked().isEmpty());
        assertEquals(10, empty.inProgress().size());
        assertTrue(empty.inProgress().stream().allMatch(b -> b.currentValue() == 0 && b.progressPercent() == 0.0));
    }

    @Test
    void workoutGoalAndUserAchievementDeclareExpectedMongoCompoundIndexes() {
        CompoundIndex goalIndex = WorkoutGoal.class.getAnnotation(CompoundIndex.class);
        assertNotNull(goalIndex);
        assertEquals("idx_goal_user_active", goalIndex.name());
        assertEquals("{'userId': 1, 'active': 1}", goalIndex.def());

        CompoundIndex achievementIndex = UserAchievement.class.getAnnotation(CompoundIndex.class);
        assertNotNull(achievementIndex);
        assertEquals("idx_achievement_user_badge", achievementIndex.name());
        assertEquals("{'userId': 1, 'badgeCode': 1}", achievementIndex.def());
        assertTrue(achievementIndex.unique());
    }
}
