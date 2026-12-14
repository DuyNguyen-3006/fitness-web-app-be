package com.fitness.activity_service.application.dto.template;

import com.fitness.activity_service.domain.models.ActivityType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

@Data
public class WorkoutTemplateRequest {
    @NotBlank(message = "Template name is required")
    @Size(max = 120, message = "Template name must be at most 120 characters")
    private String name;

    @Size(max = 500, message = "Description must be at most 500 characters")
    private String description;

    @NotNull(message = "Activity type is required")
    private ActivityType type;

    @NotNull(message = "Default duration is required")
    @Positive(message = "Default duration must be greater than 0")
    @Max(value = 1440, message = "Default duration must be at most 1440 minutes")
    private Integer defaultDuration;

    @NotNull(message = "Estimated calories is required")
    @PositiveOrZero(message = "Estimated calories must be 0 or greater")
    @Max(value = 20000, message = "Estimated calories must be at most 20000")
    private Integer estimatedCalories;

    private Map<String, Object> defaultMetrics;
}
