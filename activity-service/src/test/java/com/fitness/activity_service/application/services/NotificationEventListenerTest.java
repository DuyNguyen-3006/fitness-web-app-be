package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.notification.NotificationCreateCommand;
import com.fitness.activity_service.application.interfaces.NotificationInterface;
import com.fitness.activity_service.domain.models.NotificationType;
import com.fitness.common.events.NotificationEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class NotificationEventListenerTest {

    @Test
    void handleNotificationEventCreatesNotificationForAllValidTypesAndNormalizesLowercase() {
        NotificationInterface notificationService = mock(NotificationInterface.class);
        NotificationEventListener listener = new NotificationEventListener(notificationService);

        listener.handleNotificationEvent(new NotificationEvent(
                "user-1", "AI_RECOMMENDATION_READY", "AI Ready", "Msg 1", "act-1", Map.of("activityId", "act-1")));
        listener.handleNotificationEvent(new NotificationEvent(
                "user-1", "GOAL_ACHIEVED", "Goal Done", "Msg 2", "goal-1:2026-10-05", Map.of("goalId", "goal-1")));
        listener.handleNotificationEvent(new NotificationEvent(
                "user-1", " badge_unlocked ", "Badge!", "Msg 3", "FIRST_WORKOUT", Map.of("badgeCode", "FIRST_WORKOUT")));
        listener.handleNotificationEvent(new NotificationEvent(
                "user-1", "STREAK_AT_RISK", "Streak", "Msg 4", "streak:2026-10-06", null));

        ArgumentCaptor<NotificationCreateCommand> captor = ArgumentCaptor.forClass(NotificationCreateCommand.class);
        verify(notificationService, times(4)).createNotification(captor.capture());

        var commands = captor.getAllValues();
        assertEquals(NotificationType.AI_RECOMMENDATION_READY, commands.get(0).type());
        assertEquals("act-1", commands.get(0).referenceId());
        assertEquals(NotificationType.GOAL_ACHIEVED, commands.get(1).type());
        assertEquals("goal-1:2026-10-05", commands.get(1).referenceId());
        assertEquals(NotificationType.BADGE_UNLOCKED, commands.get(2).type());
        assertEquals("FIRST_WORKOUT", commands.get(2).referenceId());
        assertEquals(NotificationType.STREAK_AT_RISK, commands.get(3).type());
        assertEquals("streak:2026-10-06", commands.get(3).referenceId());
    }

    @Test
    void handleNotificationEventIgnoresNullMissingFieldsAndUnknownTypeWithoutThrowing() {
        NotificationInterface notificationService = mock(NotificationInterface.class);
        NotificationEventListener listener = new NotificationEventListener(notificationService);

        assertDoesNotThrow(() -> listener.handleNotificationEvent(null));
        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("   ", "GOAL_ACHIEVED", "Title", "Message", "ref", null)));
        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("user-1", "  ", "Title", "Message", "ref", null)));
        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("user-1", "GOAL_ACHIEVED", null, "Message", "ref", null)));
        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("user-1", "GOAL_ACHIEVED", "Title", "   ", "ref", null)));
        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("user-1", "BOGUS", "Title", "Message", "ref", null)));

        verifyNoInteractions(notificationService);
    }

    @Test
    void handleNotificationEventSwallowsIllegalArgumentExceptionFromService() {
        NotificationInterface notificationService = mock(NotificationInterface.class);
        doThrow(new IllegalArgumentException("Malformed payload"))
                .when(notificationService).createNotification(any(NotificationCreateCommand.class));
        NotificationEventListener listener = new NotificationEventListener(notificationService);

        assertDoesNotThrow(() -> listener.handleNotificationEvent(
                new NotificationEvent("user-1", "GOAL_ACHIEVED", "Title", "Message", "ref", null)));
        verify(notificationService).createNotification(any(NotificationCreateCommand.class));
    }

    @Test
    void publisherPublishesEventSwallowsBrokerFailuresAndIgnoresNull() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        NotificationEventPublisher publisher = new NotificationEventPublisher(rabbitTemplate);
        ReflectionTestUtils.setField(publisher, "exchange", "fitness-exchange");
        ReflectionTestUtils.setField(publisher, "routingKey", "notification.events");

        publisher.publish(null);
        verifyNoInteractions(rabbitTemplate);

        NotificationEvent event = new NotificationEvent(
                "user-1", "BADGE_UNLOCKED", "Badge", "Unlocked", "FIRST_WORKOUT", Map.of("badgeCode", "FIRST_WORKOUT"));
        publisher.publish(event);
        verify(rabbitTemplate).convertAndSend("fitness-exchange", "notification.events", event);

        doThrow(new RuntimeException("RabbitMQ down"))
                .when(rabbitTemplate).convertAndSend("fitness-exchange", "notification.events", event);
        assertDoesNotThrow(() -> publisher.publish(event));
    }
}
