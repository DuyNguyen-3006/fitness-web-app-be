package com.fitness.activity_service.application.interfaces;

import com.fitness.activity_service.application.dto.notification.NotificationCreateCommand;
import com.fitness.activity_service.application.dto.notification.NotificationListResponse;
import com.fitness.activity_service.application.dto.notification.NotificationResponse;
import com.fitness.common.api.ApiResponse;

import java.util.Optional;

public interface NotificationInterface {

    Optional<NotificationResponse> createNotification(NotificationCreateCommand command);

    ApiResponse<NotificationListResponse> getNotifications(String userId, boolean unreadOnly);

    ApiResponse<NotificationResponse> markAsRead(String notificationId, String userId);

    ApiResponse<Long> markAllAsRead(String userId);
}
