package com.fitness.activity_service.application.dto.notification;

import com.fitness.activity_service.domain.models.NotificationType;

import java.util.Map;

public record NotificationCreateCommand(
        String userId,
        NotificationType type,
        String title,
        String message,
        String referenceId,
        Map<String, Object> metadata
) {
}
