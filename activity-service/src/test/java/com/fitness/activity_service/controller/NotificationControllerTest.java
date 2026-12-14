package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.notification.NotificationListResponse;
import com.fitness.activity_service.application.dto.notification.NotificationResponse;
import com.fitness.activity_service.application.exceptions.NotificationAccessDeniedException;
import com.fitness.activity_service.application.exceptions.NotificationNotFoundException;
import com.fitness.activity_service.application.interfaces.NotificationInterface;
import com.fitness.activity_service.domain.models.NotificationType;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerTest {

    private NotificationInterface notificationService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationInterface.class);
        mvc = MockMvcBuilders
                .standaloneSetup(new NotificationController(notificationService))
                .setControllerAdvice(new ActivityExceptionHandler())
                .build();
    }

    @Test
    void happyPathsReturnExpectedEnvelopes() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 6, 15, 8, 30);
        LocalDateTime readAt = LocalDateTime.of(2026, 6, 15, 9, 0);

        NotificationResponse unreadNotification = new NotificationResponse(
                "n-1",
                "user-1",
                NotificationType.GOAL_ACHIEVED,
                "Weekly Goal Completed",
                "You hit 100% of your weekly running goal!",
                "goal-1",
                Map.of("goalId", "goal-1"),
                false,
                null,
                createdAt
        );
        NotificationResponse readNotification = new NotificationResponse(
                "n-1",
                "user-1",
                NotificationType.GOAL_ACHIEVED,
                "Weekly Goal Completed",
                "You hit 100% of your weekly running goal!",
                "goal-1",
                Map.of("goalId", "goal-1"),
                true,
                readAt,
                createdAt
        );

        when(notificationService.getNotifications("user-1", false))
                .thenReturn(ApiResponse.success(new NotificationListResponse(1L, List.of(unreadNotification))));
        when(notificationService.getNotifications("user-empty", true))
                .thenReturn(ApiResponse.success(new NotificationListResponse(0L, List.of())));
        when(notificationService.markAllAsRead("user-1"))
                .thenReturn(ApiResponse.success("All notifications marked as read", 3L));
        when(notificationService.markAsRead("n-1", "user-1"))
                .thenReturn(ApiResponse.success("Notification marked as read", readNotification));

        mvc.perform(get("/api/notifications").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.unreadCount").value(1))
                .andExpect(jsonPath("$.data.notifications[0].id").value("n-1"))
                .andExpect(jsonPath("$.data.notifications[0].read").value(false));

        mvc.perform(get("/api/notifications")
                        .header("X-User-ID", "user-empty")
                        .param("unreadOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.unreadCount").value(0))
                .andExpect(jsonPath("$.data.notifications").isArray())
                .andExpect(jsonPath("$.data.notifications").isEmpty());

        mvc.perform(patch("/api/notifications/read-all").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(3));

        verify(notificationService).markAllAsRead("user-1");
        verify(notificationService, never()).markAsRead(anyString(), anyString());

        mvc.perform(patch("/api/notifications/n-1/read").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("n-1"))
                .andExpect(jsonPath("$.data.read").value(true));

        verify(notificationService).getNotifications("user-1", false);
        verify(notificationService).getNotifications("user-empty", true);
        verify(notificationService).markAsRead("n-1", "user-1");
    }

    @Test
    void validatesHeadersQueryParamsAndMaps400403And404Errors() throws Exception {
        // Missing & blank X-User-ID on all 3 endpoints
        mvc.perform(get("/api/notifications"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(get("/api/notifications").header("X-User-ID", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(patch("/api/notifications/read-all").header("X-User-ID", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(patch("/api/notifications/n-1/read"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(patch("/api/notifications/n-1/read").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        // Invalid boolean query parameter -> 400
        mvc.perform(get("/api/notifications")
                        .header("X-User-ID", "user-1")
                        .param("unreadOnly", "invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(notificationService);

        // 404 & 403 from notificationService
        when(notificationService.markAsRead("missing", "user-1"))
                .thenThrow(new NotificationNotFoundException());
        when(notificationService.markAsRead("n-foreign", "user-1"))
                .thenThrow(new NotificationAccessDeniedException());

        mvc.perform(patch("/api/notifications/missing/read").header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Notification not found"));

        mvc.perform(patch("/api/notifications/n-foreign/read").header("X-User-ID", "user-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to notification"));
    }
}
