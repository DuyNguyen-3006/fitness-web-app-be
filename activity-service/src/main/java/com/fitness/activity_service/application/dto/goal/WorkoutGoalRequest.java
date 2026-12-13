package com.fitness.activity_service.application.dto.goal;

import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class WorkoutGoalRequest {

    @NotNull(message = "Goal period is required")
    private GoalPeriod period;

    @NotNull(message = "Goal metric is required")
    private GoalMetric metric;

    @NotNull(message = "Target value is required")
    @Positive(message = "Target value must be greater than 0")
    @Max(value = 1000000, message = "Target value must be at most 1000000")
    private Integer targetValue;

    private ActivityType activityType;
    private Boolean active;
}
