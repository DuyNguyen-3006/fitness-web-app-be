package com.fitness.activity_service.application.dto.achievement;

import com.fitness.activity_service.domain.models.BadgeCode;

public record BadgeMilestoneResponse(
        BadgeCode code,
        String title,
        String description,
        String category,
        int currentValue,
        int targetValue,
        double progressPercent
) {
}
