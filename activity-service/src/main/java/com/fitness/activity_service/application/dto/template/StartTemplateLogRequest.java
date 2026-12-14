package com.fitness.activity_service.application.dto.template;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
public class StartTemplateLogRequest {
    @Positive(message = "Duration must be greater than 0")
    @Max(value = 1440, message = "Duration must be at most 1440 minutes")
    private Integer duration;

    @PositiveOrZero(message = "Calories burned must be 0 or greater")
    @Max(value = 20000, message = "Calories burned must be at most 20000")
    private Integer caloriesBurned;

    private LocalDateTime startTime;

    private Map<String, Object> additionalMetrics;
}
