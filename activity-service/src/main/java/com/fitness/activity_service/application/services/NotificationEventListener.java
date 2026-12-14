package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.notification.NotificationCreateCommand;
import com.fitness.activity_service.application.interfaces.NotificationInterface;
import com.fitness.activity_service.domain.models.NotificationType;
import com.fitness.common.events.NotificationEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationInterface notificationService;

    @RabbitListener(queues = "${rabbitmq.notification.queue.name:notification-queue}")
    public void handleNotificationEvent(NotificationEvent event) {
        if (event == null
                || isBlank(event.userId())
                || isBlank(event.type())
                || isBlank(event.title())
                || isBlank(event.message())) {
            log.warn("Ignoring invalid notification event with missing required fields");
            return;
        }

        NotificationType notificationType;
        try {
            notificationType = NotificationType.valueOf(event.type().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            log.warn("Ignoring notification event with unknown type '{}'", event.type());
            return;
        }

        try {
            notificationService.createNotification(new NotificationCreateCommand(
                    event.userId(),
                    notificationType,
                    event.title(),
                    event.message(),
                    event.referenceId(),
                    event.metadata()
            ));
        } catch (IllegalArgumentException ex) {
            log.warn("Ignoring malformed notification event for userId={}: {}", event.userId(), ex.getMessage());
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
