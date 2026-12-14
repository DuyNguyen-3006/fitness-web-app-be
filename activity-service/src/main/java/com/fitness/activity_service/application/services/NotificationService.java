package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.notification.NotificationCreateCommand;
import com.fitness.activity_service.application.dto.notification.NotificationListResponse;
import com.fitness.activity_service.application.dto.notification.NotificationResponse;
import com.fitness.activity_service.application.exceptions.NotificationAccessDeniedException;
import com.fitness.activity_service.application.exceptions.NotificationNotFoundException;
import com.fitness.activity_service.application.interfaces.NotificationInterface;
import com.fitness.activity_service.domain.models.Notification;
import com.fitness.activity_service.infrastructure.repositories.NotificationRepository;
import com.fitness.common.api.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Slf4j
public class NotificationService implements NotificationInterface {

    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Autowired
    public NotificationService(NotificationRepository notificationRepository) {
        this(notificationRepository, Clock.systemUTC());
    }

    public NotificationService(NotificationRepository notificationRepository, Clock clock) {
        this.notificationRepository = notificationRepository;
        this.clock = clock;
    }

    @Override
    public Optional<NotificationResponse> createNotification(NotificationCreateCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("Notification command is required");
        }
        String trimmedUserId = requireNonBlank(command.userId(), "User ID is required");
        if (command.type() == null) {
            throw new IllegalArgumentException("Notification type is required");
        }
        String trimmedTitle = requireNonBlank(command.title(), "Notification title is required");
        String trimmedMessage = requireNonBlank(command.message(), "Notification message is required");
        String normalizedRef = normalizeReferenceId(command.referenceId());

        if (normalizedRef != null && notificationRepository.existsByUserIdAndTypeAndReferenceId(
                trimmedUserId,
                command.type(),
                normalizedRef
        )) {
            return Optional.empty();
        }

        Notification notification = Notification.builder()
                .userId(trimmedUserId)
                .type(command.type())
                .title(trimmedTitle)
                .message(trimmedMessage)
                .referenceId(normalizedRef)
                .metadata(copyMetadata(command.metadata()))
                .read(false)
                .readAt(null)
                .createdAt(LocalDateTime.now(clock))
                .build();

        try {
            Notification saved = notificationRepository.save(notification);
            return Optional.of(toResponse(saved));
        } catch (DuplicateKeyException ex) {
            log.debug(
                    "Duplicate notification ignored for userId={}, type={}, referenceId={}",
                    trimmedUserId,
                    command.type(),
                    normalizedRef
            );
            return Optional.empty();
        }
    }

    @Override
    public ApiResponse<NotificationListResponse> getNotifications(String userId, boolean unreadOnly) {
        String trimmedUserId = requireNonBlank(userId, "User ID is required");

        List<Notification> rawNotifications = unreadOnly
                ? notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDesc(trimmedUserId)
                : notificationRepository.findByUserIdOrderByCreatedAtDesc(trimmedUserId);

        List<NotificationResponse> responses;
        if (rawNotifications == null || rawNotifications.isEmpty()) {
            responses = List.of();
        } else {
            responses = new ArrayList<>(rawNotifications.size());
            for (Notification notification : rawNotifications) {
                if (notification != null) {
                    responses.add(toResponse(notification));
                }
            }
        }

        long unreadCount = notificationRepository.countByUserIdAndReadFalse(trimmedUserId);
        return ApiResponse.success(new NotificationListResponse(unreadCount, responses));
    }

    @Override
    public ApiResponse<NotificationResponse> markAsRead(String notificationId, String userId) {
        String trimmedId = requireNonBlank(notificationId, "Notification ID is required");
        String trimmedUserId = requireNonBlank(userId, "User ID is required");

        Notification notification = notificationRepository.findById(trimmedId)
                .orElseThrow(NotificationNotFoundException::new);

        if (!trimmedUserId.equals(notification.getUserId())) {
            throw new NotificationAccessDeniedException();
        }

        Notification result = notification;
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(LocalDateTime.now(clock));
            result = notificationRepository.save(notification);
        }

        return ApiResponse.success("Notification marked as read", toResponse(result));
    }

    @Override
    public ApiResponse<Long> markAllAsRead(String userId) {
        String trimmedUserId = requireNonBlank(userId, "User ID is required");

        List<Notification> unreadNotifications = notificationRepository
                .findByUserIdAndReadFalseOrderByCreatedAtDesc(trimmedUserId);

        if (unreadNotifications == null || unreadNotifications.isEmpty()) {
            return ApiResponse.success("No unread notifications", 0L);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        List<Notification> toUpdate = new ArrayList<>(unreadNotifications.size());
        for (Notification notification : unreadNotifications) {
            if (notification != null && !notification.isRead()) {
                notification.setRead(true);
                notification.setReadAt(now);
                toUpdate.add(notification);
            }
        }

        if (toUpdate.isEmpty()) {
            return ApiResponse.success("No unread notifications", 0L);
        }

        notificationRepository.saveAll(toUpdate);
        return ApiResponse.success("All notifications marked as read", (long) toUpdate.size());
    }

    private String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private String normalizeReferenceId(String referenceId) {
        if (referenceId == null || referenceId.isBlank()) {
            return null;
        }
        return referenceId.trim();
    }

    private Map<String, Object> copyMetadata(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            if (entry.getKey() != null) {
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        return copy.isEmpty() ? null : copy;
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getUserId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getReferenceId(),
                copyMetadata(notification.getMetadata()),
                notification.isRead(),
                notification.getReadAt(),
                notification.getCreatedAt()
        );
    }
}
