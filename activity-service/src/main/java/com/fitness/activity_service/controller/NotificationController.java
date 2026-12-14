package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.notification.NotificationListResponse;
import com.fitness.activity_service.application.dto.notification.NotificationResponse;
import com.fitness.activity_service.application.interfaces.NotificationInterface;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationInterface notificationService;

    @GetMapping
    public ResponseEntity<ApiResponse<NotificationListResponse>> getNotifications(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(notificationService.getNotifications(userId.trim(), unreadOnly));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Long>> markAllAsRead(
            @RequestHeader(name = "X-User-ID") String userId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(notificationService.markAllAsRead(userId.trim()));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(
            @PathVariable(name = "id") String id,
            @RequestHeader(name = "X-User-ID") String userId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(notificationService.markAsRead(id, userId.trim()));
    }
}
