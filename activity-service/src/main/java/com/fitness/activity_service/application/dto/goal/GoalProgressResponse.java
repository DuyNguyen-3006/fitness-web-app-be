package com.fitness.activity_service.application.dto.goal;

import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;

import java.time.LocalDate;

public record GoalProgressResponse(
        String goalId,
        GoalPeriod period,
        GoalMetric metric,
        ActivityType activityType,
        int targetValue,
        int currentValue,
        int remainingValue,
        double progressPercent,
        boolean achieved,
        LocalDate periodStart,
        LocalDate periodEnd,
        String timezone
) {
}
