package com.fitness.activity_service.application.dto.notification;

import com.fitness.activity_service.domain.models.NotificationType;

import java.time.LocalDateTime;
import java.util.Map;

public record NotificationResponse(
        String id,
        String userId,
        NotificationType type,
        String title,
        String message,
        String referenceId,
        Map<String, Object> metadata,
        boolean read,
        LocalDateTime readAt,
        LocalDateTime createdAt
) {
}
