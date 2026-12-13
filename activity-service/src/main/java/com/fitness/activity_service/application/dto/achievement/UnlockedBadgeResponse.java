package com.fitness.activity_service.application.dto.achievement;

import com.fitness.activity_service.domain.models.BadgeCode;

import java.time.LocalDateTime;

public record UnlockedBadgeResponse(
        BadgeCode code,
        String title,
        String description,
        String category,
        int threshold,
        LocalDateTime unlockedAt,
        String triggerActivityId
) {
}
