package com.fitness.activity_service.application.dto.notification;

import java.util.List;

public record NotificationListResponse(
        long unreadCount,
        List<NotificationResponse> notifications
) {
}
