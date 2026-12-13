package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalRequest;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalResponse;
import com.fitness.activity_service.application.exceptions.GoalAccessDeniedException;
import com.fitness.activity_service.application.exceptions.GoalNotFoundException;
import com.fitness.activity_service.application.interfaces.WorkoutGoalInterface;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.GoalPeriod;
import com.fitness.activity_service.domain.models.WorkoutGoal;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.activity_service.infrastructure.repositories.WorkoutGoalRepository;
import com.fitness.common.api.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

@Service
public class WorkoutGoalService implements WorkoutGoalInterface {

    private static final int MAX_TARGET_VALUE = 1_000_000;

    private final WorkoutGoalRepository workoutGoalRepository;
    private final ActivityRepository activityRepository;
    private final Clock clock;

    @Autowired
    public WorkoutGoalService(
            WorkoutGoalRepository workoutGoalRepository,
            ActivityRepository activityRepository
    ) {
        this(workoutGoalRepository, activityRepository, Clock.systemUTC());
    }

    public WorkoutGoalService(
            WorkoutGoalRepository workoutGoalRepository,
            ActivityRepository activityRepository,
            Clock clock
    ) {
        this.workoutGoalRepository = workoutGoalRepository;
        this.activityRepository = activityRepository;
        this.clock = clock;
    }

    @Override
    public ApiResponse<WorkoutGoalResponse> createGoal(String userId, WorkoutGoalRequest request) {
        String trimmedUserId = requireUserId(userId);
        validateGoalRequest(request);

        LocalDateTime now = LocalDateTime.now(clock);
        boolean active = request.getActive() == null || request.getActive();
        WorkoutGoal goal = WorkoutGoal.builder()
                .userId(trimmedUserId)
                .period(request.getPeriod())
                .metric(request.getMetric())
                .targetValue(request.getTargetValue())
                .activityType(request.getActivityType())
                .active(active)
                .createdAt(now)
                .updatedAt(now)
                .build();

        WorkoutGoal saved = workoutGoalRepository.save(goal);
        return ApiResponse.success("Workout goal created successfully", toResponse(saved));
    }

    @Override
    public ApiResponse<List<WorkoutGoalResponse>> getGoals(String userId, boolean activeOnly) {
        String trimmedUserId = requireUserId(userId);
        List<WorkoutGoal> rawGoals = activeOnly
                ? workoutGoalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc(trimmedUserId)
                : workoutGoalRepository.findByUserIdOrderByCreatedAtDesc(trimmedUserId);
        if (rawGoals == null || rawGoals.isEmpty()) {
            return ApiResponse.success(List.of());
        }
        List<WorkoutGoalResponse> responses = new ArrayList<>(rawGoals.size());
        for (WorkoutGoal goal : rawGoals) {
            if (goal != null) {
                responses.add(toResponse(goal));
            }
        }
        return ApiResponse.success(responses);
    }

    @Override
    public ApiResponse<WorkoutGoalResponse> updateGoal(String goalId, String userId, WorkoutGoalRequest request) {
        String trimmedGoalId = requireGoalId(goalId);
        String trimmedUserId = requireUserId(userId);
        validateGoalRequest(request);

        WorkoutGoal existing = workoutGoalRepository.findById(trimmedGoalId)
                .orElseThrow(GoalNotFoundException::new);
        if (!trimmedUserId.equals(existing.getUserId())) {
            throw new GoalAccessDeniedException();
        }

        existing.setPeriod(request.getPeriod());
        existing.setMetric(request.getMetric());
        existing.setTargetValue(request.getTargetValue());
        existing.setActivityType(request.getActivityType());
        if (request.getActive() != null) {
            existing.setActive(request.getActive());
        }
        existing.setUpdatedAt(LocalDateTime.now(clock));

        WorkoutGoal saved = workoutGoalRepository.save(existing);
        return ApiResponse.success("Workout goal updated successfully", toResponse(saved));
    }

    @Override
    public ApiResponse<Void> deleteGoal(String goalId, String userId) {
        String trimmedGoalId = requireGoalId(goalId);
        String trimmedUserId = requireUserId(userId);

        WorkoutGoal existing = workoutGoalRepository.findById(trimmedGoalId)
                .orElseThrow(GoalNotFoundException::new);
        if (!trimmedUserId.equals(existing.getUserId())) {
            throw new GoalAccessDeniedException();
        }

        workoutGoalRepository.delete(existing);
        return ApiResponse.success("Workout goal deleted successfully", null);
    }

    @Override
    public ApiResponse<List<GoalProgressResponse>> getCurrentProgress(String userId, String timezone) {
        String trimmedUserId = requireUserId(userId);
        ResolvedZone zone = resolveZone(timezone);

        List<WorkoutGoal> rawGoals = workoutGoalRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc(trimmedUserId);
        if (rawGoals == null || rawGoals.isEmpty()) {
            return ApiResponse.success(List.of());
        }

        List<Activity> rawActivities = activityRepository.findByUserIdOrderByStartTimeDesc(trimmedUserId);
        List<Activity> activities = rawActivities == null ? List.of() : rawActivities;

        LocalDate today = LocalDate.now(clock.withZone(zone.zoneId()));
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(6);
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        LocalDate earliestStart = weekStart.isBefore(monthStart) ? weekStart : monthStart;

        List<DatedActivity> windowActivities = new ArrayList<>();
        for (Activity activity : activities) {
            if (activity == null) {
                continue;
            }
            LocalDate activityDate = toUserDate(effectiveTimestamp(activity), zone.zoneId());
            if (activityDate == null || activityDate.isBefore(earliestStart) || activityDate.isAfter(today)) {
                continue;
            }
            windowActivities.add(new DatedActivity(activity, activityDate));
        }

        List<GoalProgressResponse> progressList = new ArrayList<>(rawGoals.size());
        for (WorkoutGoal goal : rawGoals) {
            if (goal == null) {
                continue;
            }
            LocalDate periodStart = goal.getPeriod() == GoalPeriod.MONTHLY ? monthStart : weekStart;
            LocalDate periodEnd = goal.getPeriod() == GoalPeriod.MONTHLY ? monthEnd : weekEnd;
            int currentValue = computeCurrentValue(goal, windowActivities, periodStart);
            int targetValue = goal.getTargetValue() != null ? goal.getTargetValue() : 0;
            int remainingValue = Math.max(0, targetValue - currentValue);
            double progressPercent = targetValue <= 0
                    ? 0.0
                    : Math.min(100.0, round2(currentValue * 100.0 / targetValue));
            boolean achieved = targetValue > 0 && currentValue >= targetValue;

            progressList.add(new GoalProgressResponse(
                    goal.getId(),
                    goal.getPeriod(),
                    goal.getMetric(),
                    goal.getActivityType(),
                    targetValue,
                    currentValue,
                    remainingValue,
                    progressPercent,
                    achieved,
                    periodStart,
                    periodEnd,
                    zone.label()
            ));
        }

        return ApiResponse.success(progressList);
    }

    private int computeCurrentValue(
            WorkoutGoal goal,
            List<DatedActivity> windowActivities,
            LocalDate periodStart
    ) {
        ActivityType requiredType = goal.getActivityType();
        long total = 0L;
        for (DatedActivity dated : windowActivities) {
            if (dated.date().isBefore(periodStart)) {
                continue;
            }
            Activity activity = dated.activity();
            if (requiredType != null && requiredType != activity.getType()) {
                continue;
            }
            switch (goal.getMetric()) {
                case SESSIONS -> total += 1L;
                case DURATION_MINUTES -> total += activity.getDuration() != null
                        ? Math.max(0, activity.getDuration())
                        : 0;
                case CALORIES_BURNED -> total += activity.getCaloriesBurned() != null
                        ? Math.max(0, activity.getCaloriesBurned())
                        : 0;
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    private WorkoutGoalResponse toResponse(WorkoutGoal goal) {
        return new WorkoutGoalResponse(
                goal.getId(),
                goal.getUserId(),
                goal.getPeriod(),
                goal.getMetric(),
                goal.getTargetValue(),
                goal.getActivityType(),
                goal.isActive(),
                goal.getCreatedAt(),
                goal.getUpdatedAt()
        );
    }

    private String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        return userId.trim();
    }

    private String requireGoalId(String goalId) {
        if (goalId == null || goalId.isBlank()) {
            throw new IllegalArgumentException("Goal ID is required");
        }
        return goalId.trim();
    }

    private void validateGoalRequest(WorkoutGoalRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Workout goal request is required");
        }
        if (request.getPeriod() == null) {
            throw new IllegalArgumentException("Goal period is required");
        }
        if (request.getMetric() == null) {
            throw new IllegalArgumentException("Goal metric is required");
        }
        if (request.getTargetValue() == null || request.getTargetValue() <= 0) {
            throw new IllegalArgumentException("Target value must be greater than 0");
        }
        if (request.getTargetValue() > MAX_TARGET_VALUE) {
            throw new IllegalArgumentException("Target value must be at most " + MAX_TARGET_VALUE);
        }
    }

    private ResolvedZone resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return new ResolvedZone(ZoneOffset.UTC, "UTC");
        }
        String trimmed = timezone.trim();
        try {
            ZoneId zoneId = ZoneId.of(trimmed);
            return new ResolvedZone(zoneId, zoneId.getId());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid timezone: " + timezone);
        }
    }

    private LocalDateTime effectiveTimestamp(Activity activity) {
        return activity.getStartTime() != null ? activity.getStartTime() : activity.getCreatedAt();
    }

    private LocalDate toUserDate(LocalDateTime effectiveTime, ZoneId zoneId) {
        if (effectiveTime == null) {
            return null;
        }
        return effectiveTime.atOffset(ZoneOffset.UTC).atZoneSameInstant(zoneId).toLocalDate();
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private record ResolvedZone(ZoneId zoneId, String label) {
    }

    private record DatedActivity(Activity activity, LocalDate date) {
    }
}
