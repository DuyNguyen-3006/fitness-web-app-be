package com.fitness.activity_service.application.dto.goal;

import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;

import java.time.LocalDateTime;

public record WorkoutGoalResponse(
        String id,
        String userId,
        GoalPeriod period,
        GoalMetric metric,
        Integer targetValue,
        ActivityType activityType,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
