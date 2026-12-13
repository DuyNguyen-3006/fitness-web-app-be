package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalRequest;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalResponse;
import com.fitness.activity_service.application.exceptions.GoalAccessDeniedException;
import com.fitness.activity_service.application.exceptions.GoalNotFoundException;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;
import com.fitness.activity_service.domain.models.WorkoutGoal;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.activity_service.infrastructure.repositories.WorkoutGoalRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkoutGoalServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-06-14T15:00:00Z");

    private WorkoutGoalService createService(
            WorkoutGoalRepository goalRepository,
            ActivityRepository activityRepository,
            Instant instant
    ) {
        return new WorkoutGoalService(
                goalRepository,
                activityRepository,
                Clock.fixed(instant, ZoneOffset.UTC)
        );
    }

    @Test
    void createGoalDefaultsActiveToTrueAndSetsAuditTimestamps() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        WorkoutGoalService service = createService(goalRepository, activityRepository, FIXED_INSTANT);

        WorkoutGoalRequest request = new WorkoutGoalRequest();
        request.setPeriod(GoalPeriod.WEEKLY);
        request.setMetric(GoalMetric.SESSIONS);
        request.setTargetValue(4);
        request.setActivityType(ActivityType.RUNNING);

        when(goalRepository.save(any(WorkoutGoal.class))).thenAnswer(invocation -> {
            WorkoutGoal goal = invocation.getArgument(0);
            goal.setId("goal-1");
            return goal;
        });

        ApiResponse<WorkoutGoalResponse> result = service.createGoal(" user-1 ", request);

        ArgumentCaptor<WorkoutGoal> captor = ArgumentCaptor.forClass(WorkoutGoal.class);
        verify(goalRepository).save(captor.capture());
        WorkoutGoal saved = captor.getValue();
        assertEquals("user-1", saved.getUserId());
        assertTrue(saved.isActive());
        assertEquals(LocalDateTime.of(2026, 6, 14, 15, 0), saved.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 6, 14, 15, 0), saved.getUpdatedAt());

        assertTrue(result.success());
        assertEquals("Workout goal created successfully", result.message());
        assertEquals("goal-1", result.data().id());
        assertEquals(GoalPeriod.WEEKLY, result.data().period());
        assertEquals(GoalMetric.SESSIONS, result.data().metric());
        assertEquals(4, result.data().targetValue());
        assertEquals(ActivityType.RUNNING, result.data().activityType());
        assertTrue(result.data().active());
    }

    @Test
    void getGoalsSupportsAllAndActiveOnlyAndEmptyResults() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        WorkoutGoalService service = createService(goalRepository, activityRepository, FIXED_INSTANT);

        WorkoutGoal activeGoal = WorkoutGoal.builder()
                .id("g1").userId("user-1").period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.SESSIONS).targetValue(3).active(true).build();
        WorkoutGoal inactiveGoal = WorkoutGoal.builder()
                .id("g2").userId("user-1").period(GoalPeriod.MONTHLY)
                .metric(GoalMetric.CALORIES_BURNED).targetValue(5000).active(false).build();

        when(goalRepository.findByUserIdOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(activeGoal, inactiveGoal));
        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(activeGoal));
        when(goalRepository.findByUserIdOrderByCreatedAtDesc("empty-user"))
                .thenReturn(List.of());

        ApiResponse<List<WorkoutGoalResponse>> all = service.getGoals(" user-1 ", false);
        assertTrue(all.success());
        assertEquals(List.of("g1", "g2"), all.data().stream().map(WorkoutGoalResponse::id).toList());

        ApiResponse<List<WorkoutGoalResponse>> onlyActive = service.getGoals("user-1", true);
        assertEquals(List.of("g1"), onlyActive.data().stream().map(WorkoutGoalResponse::id).toList());

        ApiResponse<List<WorkoutGoalResponse>> empty = service.getGoals("empty-user", false);
        assertTrue(empty.success());
        assertTrue(empty.data().isEmpty());
    }

    @Test
    void updateAndDeleteGoalPreserveImmutableFieldsAndEnforceOwnershipAndNotFound() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        Instant updateInstant = Instant.parse("2026-06-15T12:00:00Z");
        WorkoutGoalService service = createService(goalRepository, activityRepository, updateInstant);

        LocalDateTime createdAt = LocalDateTime.of(2026, 6, 1, 8, 0);
        WorkoutGoal existing = WorkoutGoal.builder()
                .id("goal-1")
                .userId("user-1")
                .period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.SESSIONS)
                .targetValue(3)
                .activityType(ActivityType.RUNNING)
                .active(true)
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .build();

        when(goalRepository.findById("goal-1")).thenReturn(Optional.of(existing));
        when(goalRepository.findById("missing")).thenReturn(Optional.empty());
        when(goalRepository.save(any(WorkoutGoal.class))).thenAnswer(invocation -> invocation.getArgument(0));

        WorkoutGoalRequest updateRequest = new WorkoutGoalRequest();
        updateRequest.setPeriod(GoalPeriod.MONTHLY);
        updateRequest.setMetric(GoalMetric.DURATION_MINUTES);
        updateRequest.setTargetValue(300);
        updateRequest.setActivityType(null);
        updateRequest.setActive(false);

        ApiResponse<WorkoutGoalResponse> updated = service.updateGoal("goal-1", " user-1 ", updateRequest);
        assertTrue(updated.success());
        assertEquals("goal-1", updated.data().id());
        assertEquals("user-1", updated.data().userId());
        assertEquals(createdAt, updated.data().createdAt());
        assertEquals(LocalDateTime.of(2026, 6, 15, 12, 0), updated.data().updatedAt());
        assertEquals(GoalPeriod.MONTHLY, updated.data().period());
        assertEquals(GoalMetric.DURATION_MINUTES, updated.data().metric());
        assertEquals(300, updated.data().targetValue());
        assertNull(updated.data().activityType());
        assertFalse(updated.data().active());

        assertThrows(GoalAccessDeniedException.class,
                () -> service.updateGoal("goal-1", "user-2", updateRequest));
        assertThrows(GoalNotFoundException.class,
                () -> service.updateGoal("missing", "user-1", updateRequest));

        assertThrows(GoalAccessDeniedException.class,
                () -> service.deleteGoal("goal-1", "user-2"));
        assertThrows(GoalNotFoundException.class,
                () -> service.deleteGoal("missing", "user-1"));

        ApiResponse<Void> deleted = service.deleteGoal("goal-1", "user-1");
        assertTrue(deleted.success());
        assertEquals("Workout goal deleted successfully", deleted.message());
        verify(goalRepository).delete(existing);
    }

    @Test
    void validatesInputsBeforeQueryingRepositories() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        WorkoutGoalService service = createService(goalRepository, activityRepository, FIXED_INSTANT);

        WorkoutGoalRequest valid = new WorkoutGoalRequest();
        valid.setPeriod(GoalPeriod.WEEKLY);
        valid.setMetric(GoalMetric.SESSIONS);
        valid.setTargetValue(5);

        WorkoutGoalRequest zeroTarget = new WorkoutGoalRequest();
        zeroTarget.setPeriod(GoalPeriod.WEEKLY);
        zeroTarget.setMetric(GoalMetric.SESSIONS);
        zeroTarget.setTargetValue(0);

        WorkoutGoalRequest overMaxTarget = new WorkoutGoalRequest();
        overMaxTarget.setPeriod(GoalPeriod.WEEKLY);
        overMaxTarget.setMetric(GoalMetric.SESSIONS);
        overMaxTarget.setTargetValue(1_000_001);

        assertThrows(IllegalArgumentException.class, () -> service.createGoal(" ", valid));
        assertThrows(IllegalArgumentException.class, () -> service.createGoal("user-1", null));
        assertThrows(IllegalArgumentException.class, () -> service.createGoal("user-1", zeroTarget));
        assertThrows(IllegalArgumentException.class, () -> service.createGoal("user-1", overMaxTarget));
        assertThrows(IllegalArgumentException.class, () -> service.getGoals(null, false));
        assertThrows(IllegalArgumentException.class, () -> service.updateGoal(" ", "user-1", valid));
        assertThrows(IllegalArgumentException.class, () -> service.deleteGoal(null, "user-1"));
        assertThrows(IllegalArgumentException.class, () -> service.getCurrentProgress(" ", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getCurrentProgress("user-1", "Mars/Olympus"));

        verifyNoInteractions(goalRepository, activityRepository);
    }

    @Test
    void weeklyProgressResetsOnMondayRollover() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);

        WorkoutGoal weeklyGoal = WorkoutGoal.builder()
                .id("weekly-1")
                .userId("user-1")
                .period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.SESSIONS)
                .targetValue(2)
                .active(true)
                .build();
        Activity sundayRun = Activity.builder()
                .id("act-sun")
                .userId("user-1")
                .type(ActivityType.RUNNING)
                .duration(30)
                .caloriesBurned(300)
                .startTime(LocalDateTime.of(2026, 6, 14, 10, 0))
                .build();

        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(weeklyGoal));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(sundayRun));

        // Sunday 2026-06-14 -> counts in week 2026-06-08 .. 2026-06-14
        WorkoutGoalService sundayService = createService(
                goalRepository, activityRepository, Instant.parse("2026-06-14T15:00:00Z"));
        GoalProgressResponse sundayProgress = sundayService.getCurrentProgress("user-1", "UTC").data().get(0);
        assertEquals(1, sundayProgress.currentValue());
        assertEquals(1, sundayProgress.remainingValue());
        assertEquals(50.0, sundayProgress.progressPercent());
        assertFalse(sundayProgress.achieved());
        assertEquals(LocalDate.of(2026, 6, 8), sundayProgress.periodStart());
        assertEquals(LocalDate.of(2026, 6, 14), sundayProgress.periodEnd());

        // Monday 2026-06-15 -> new week 2026-06-15 .. 2026-06-21 resets progress to 0
        WorkoutGoalService mondayService = createService(
                goalRepository, activityRepository, Instant.parse("2026-06-15T09:00:00Z"));
        GoalProgressResponse mondayProgress = mondayService.getCurrentProgress("user-1", "UTC").data().get(0);
        assertEquals(0, mondayProgress.currentValue());
        assertEquals(2, mondayProgress.remainingValue());
        assertEquals(0.0, mondayProgress.progressPercent());
        assertFalse(mondayProgress.achieved());
        assertEquals(LocalDate.of(2026, 6, 15), mondayProgress.periodStart());
        assertEquals(LocalDate.of(2026, 6, 21), mondayProgress.periodEnd());
    }

    @Test
    void monthlyProgressResetsOnFirstDayOfMonth() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);

        WorkoutGoal monthlyGoal = WorkoutGoal.builder()
                .id("monthly-1")
                .userId("user-1")
                .period(GoalPeriod.MONTHLY)
                .metric(GoalMetric.DURATION_MINUTES)
                .targetValue(100)
                .active(true)
                .build();
        Activity mayWorkout = Activity.builder()
                .id("act-may")
                .userId("user-1")
                .type(ActivityType.CYCLING)
                .duration(80)
                .caloriesBurned(600)
                .startTime(LocalDateTime.of(2026, 5, 31, 9, 0))
                .build();
        Activity juneWorkout = Activity.builder()
                .id("act-june")
                .userId("user-1")
                .type(ActivityType.CYCLING)
                .duration(40)
                .caloriesBurned(320)
                .startTime(LocalDateTime.of(2026, 6, 1, 7, 0))
                .build();

        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(monthlyGoal));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(mayWorkout));

        WorkoutGoalService mayService = createService(
                goalRepository, activityRepository, Instant.parse("2026-05-31T18:00:00Z"));
        GoalProgressResponse mayProgress = mayService.getCurrentProgress("user-1", "UTC").data().get(0);
        assertEquals(80, mayProgress.currentValue());
        assertEquals(LocalDate.of(2026, 5, 1), mayProgress.periodStart());
        assertEquals(LocalDate.of(2026, 5, 31), mayProgress.periodEnd());

        // Rollover to 2026-06-01 -> May activity resets, only June activity counts
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(juneWorkout, mayWorkout));
        WorkoutGoalService juneService = createService(
                goalRepository, activityRepository, Instant.parse("2026-06-01T10:00:00Z"));
        GoalProgressResponse juneProgress = juneService.getCurrentProgress("user-1", "UTC").data().get(0);
        assertEquals(40, juneProgress.currentValue());
        assertEquals(60, juneProgress.remainingValue());
        assertEquals(40.0, juneProgress.progressPercent());
        assertFalse(juneProgress.achieved());
        assertEquals(LocalDate.of(2026, 6, 1), juneProgress.periodStart());
        assertEquals(LocalDate.of(2026, 6, 30), juneProgress.periodEnd());
    }

    @Test
    void timezoneBoundaryShiftsActivityDateAcrossWeeks() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);

        WorkoutGoal weeklyGoal = WorkoutGoal.builder()
                .id("weekly-tz")
                .userId("user-1")
                .period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.SESSIONS)
                .targetValue(2)
                .active(true)
                .build();

        // 2026-06-14T18:30Z == 2026-06-15T01:30+07:00 (Monday in Asia/Ho_Chi_Minh)
        Activity lateSundayUtc = Activity.builder()
                .id("act-shift")
                .userId("user-1")
                .type(ActivityType.RUNNING)
                .duration(30)
                .caloriesBurned(250)
                .startTime(LocalDateTime.of(2026, 6, 14, 18, 30))
                .build();
        // 2026-06-14T10:00Z == 2026-06-14T17:00+07:00 (Sunday in both UTC and Asia/Ho_Chi_Minh)
        Activity earlierSunday = Activity.builder()
                .id("act-sun")
                .userId("user-1")
                .type(ActivityType.RUNNING)
                .duration(25)
                .caloriesBurned(200)
                .startTime(LocalDateTime.of(2026, 6, 14, 10, 0))
                .build();

        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(weeklyGoal));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(lateSundayUtc, earlierSunday));

        // Clock is 2026-06-14T18:45Z (Sunday in UTC, Monday in Asia/Ho_Chi_Minh)
        WorkoutGoalService service = createService(
                goalRepository, activityRepository, Instant.parse("2026-06-14T18:45:00Z"));

        GoalProgressResponse utcProgress = service.getCurrentProgress("user-1", "UTC").data().get(0);
        assertEquals(2, utcProgress.currentValue());
        assertTrue(utcProgress.achieved());
        assertEquals("UTC", utcProgress.timezone());
        assertEquals(LocalDate.of(2026, 6, 8), utcProgress.periodStart());

        GoalProgressResponse hcmProgress = service.getCurrentProgress("user-1", "Asia/Ho_Chi_Minh").data().get(0);
        assertEquals(1, hcmProgress.currentValue());
        assertFalse(hcmProgress.achieved());
        assertEquals("Asia/Ho_Chi_Minh", hcmProgress.timezone());
        assertEquals(LocalDate.of(2026, 6, 15), hcmProgress.periodStart());
        assertEquals(LocalDate.of(2026, 6, 21), hcmProgress.periodEnd());
    }

    @Test
    void computesAllMetricsActivityTypeFilterCappingAndEmptyActiveGoals() {
        WorkoutGoalRepository goalRepository = mock(WorkoutGoalRepository.class);
        ActivityRepository activityRepository = mock(ActivityRepository.class);
        WorkoutGoalService service = createService(
                goalRepository, activityRepository, Instant.parse("2026-06-12T12:00:00Z"));

        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("empty"))
                .thenReturn(List.of());
        ApiResponse<List<GoalProgressResponse>> emptyResult = service.getCurrentProgress("empty", null);
        assertTrue(emptyResult.success());
        assertTrue(emptyResult.data().isEmpty());
        verifyNoInteractions(activityRepository);

        WorkoutGoal sessionsRunningGoal = WorkoutGoal.builder()
                .id("g-sessions").userId("user-1").period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.SESSIONS).activityType(ActivityType.RUNNING)
                .targetValue(1).active(true).build();
        WorkoutGoal durationAllGoal = WorkoutGoal.builder()
                .id("g-duration").userId("user-1").period(GoalPeriod.WEEKLY)
                .metric(GoalMetric.DURATION_MINUTES).activityType(null)
                .targetValue(100).active(true).build();
        WorkoutGoal caloriesCyclingGoal = WorkoutGoal.builder()
                .id("g-calories").userId("user-1").period(GoalPeriod.MONTHLY)
                .metric(GoalMetric.CALORIES_BURNED).activityType(ActivityType.CYCLING)
                .targetValue(300).active(true).build();

        Activity run1 = Activity.builder()
                .id("a1").userId("user-1").type(ActivityType.RUNNING)
                .duration(35).caloriesBurned(320)
                .startTime(LocalDateTime.of(2026, 6, 10, 8, 0)).build();
        Activity run2FallbackCreatedAt = Activity.builder()
                .id("a2").userId("user-1").type(ActivityType.RUNNING)
                .duration(25).caloriesBurned(210)
                .createdAt(LocalDateTime.of(2026, 6, 11, 8, 0)).build();
        Activity cyclingNegativeClamped = Activity.builder()
                .id("a3").userId("user-1").type(ActivityType.CYCLING)
                .duration(-10).caloriesBurned(200)
                .startTime(LocalDateTime.of(2026, 6, 12, 8, 0)).build();
        Activity futureIgnored = Activity.builder()
                .id("a4").userId("user-1").type(ActivityType.RUNNING)
                .duration(99).caloriesBurned(999)
                .startTime(LocalDateTime.of(2026, 6, 13, 8, 0)).build();

        when(goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(sessionsRunningGoal, durationAllGoal, caloriesCyclingGoal));
        when(activityRepository.findByUserIdOrderByStartTimeDesc("user-1"))
                .thenReturn(List.of(run1, run2FallbackCreatedAt, cyclingNegativeClamped, futureIgnored));

        List<GoalProgressResponse> progress = service.getCurrentProgress("user-1", "").data();
        assertEquals(3, progress.size());

        // g-sessions: 2 RUNNING sessions vs target 1 -> capped at 100.0%, remaining = 0, achieved = true
        GoalProgressResponse sessionsProgress = progress.get(0);
        assertEquals(2, sessionsProgress.currentValue());
        assertEquals(0, sessionsProgress.remainingValue());
        assertEquals(100.0, sessionsProgress.progressPercent());
        assertTrue(sessionsProgress.achieved());

        // g-duration: 35 + 25 + 0 (negative clamped) = 60 vs target 100
        GoalProgressResponse durationProgress = progress.get(1);
        assertEquals(60, durationProgress.currentValue());
        assertEquals(40, durationProgress.remainingValue());
        assertEquals(60.0, durationProgress.progressPercent());
        assertFalse(durationProgress.achieved());

        // g-calories: cycling only = 200 vs target 300
        GoalProgressResponse caloriesProgress = progress.get(2);
        assertEquals(200, caloriesProgress.currentValue());
        assertEquals(100, caloriesProgress.remainingValue());
        assertEquals(66.67, caloriesProgress.progressPercent());
        assertFalse(caloriesProgress.achieved());

        // Loaded once each, no N+1 queries
        verify(goalRepository).findByUserIdAndActiveTrueOrderByCreatedAtDesc("user-1");
        verify(activityRepository).findByUserIdOrderByStartTimeDesc("user-1");
        verify(activityRepository, never()).findByUserIdAndTypeOrderByStartTimeDesc(any(), any());
    }
}
