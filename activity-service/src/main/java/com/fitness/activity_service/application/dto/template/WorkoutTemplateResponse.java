package com.fitness.activity_service.application.dto.template;

import com.fitness.activity_service.domain.models.ActivityType;

import java.time.LocalDateTime;
import java.util.Map;

public record WorkoutTemplateResponse(
        String id,
        String userId,
        String systemCode,
        boolean systemTemplate,
        String name,
        String description,
        ActivityType type,
        Integer defaultDuration,
        Integer estimatedCalories,
        Map<String, Object> defaultMetrics,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
