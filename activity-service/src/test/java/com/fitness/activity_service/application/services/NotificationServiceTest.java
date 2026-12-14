package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.notification.NotificationCreateCommand;
import com.fitness.activity_service.application.dto.notification.NotificationListResponse;
import com.fitness.activity_service.application.dto.notification.NotificationResponse;
import com.fitness.activity_service.application.exceptions.NotificationAccessDeniedException;
import com.fitness.activity_service.application.exceptions.NotificationNotFoundException;
import com.fitness.activity_service.domain.models.Notification;
import com.fitness.activity_service.domain.models.NotificationType;
import com.fitness.activity_service.infrastructure.repositories.NotificationRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-14T13:00:00Z");
    private static final LocalDateTime FIXED_NOW = LocalDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    private NotificationService createService(NotificationRepository repository) {
        return new NotificationService(repository, Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC));
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void createNotificationCreatesForAllTypesWithTrimmingAndDefensiveMetadataCopy(NotificationType type) {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        Map<String, Object> callerMetadata = new LinkedHashMap<>();
        callerMetadata.put("source", "test");
        callerMetadata.put(null, "ignored");
        callerMetadata.put("count", 3);

        NotificationCreateCommand command = new NotificationCreateCommand(
                "  user-1  ",
                type,
                "  Title for " + type.name() + "  ",
                "  Message body  ",
                "  ref-123  ",
                callerMetadata
        );

        when(repository.existsByUserIdAndTypeAndReferenceId("user-1", type, "ref-123")).thenReturn(false);
        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification doc = inv.getArgument(0);
            doc.setId("notif-1");
            return doc;
        });

        Optional<NotificationResponse> result = service.createNotification(command);

        // Mutating caller map after call must not affect saved document or returned DTO
        callerMetadata.put("source", "mutated");
        callerMetadata.put("extra", true);

        assertTrue(result.isPresent());
        NotificationResponse response = result.get();
        assertEquals("notif-1", response.id());
        assertEquals("user-1", response.userId());
        assertEquals(type, response.type());
        assertEquals("Title for " + type.name(), response.title());
        assertEquals("Message body", response.message());
        assertEquals("ref-123", response.referenceId());
        assertFalse(response.read());
        assertNull(response.readAt());
        assertEquals(FIXED_NOW, response.createdAt());
        assertEquals(Map.of("source", "test", "count", 3), response.metadata());

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(captor.capture());
        Notification saved = captor.getValue();
        assertEquals("user-1", saved.getUserId());
        assertEquals(type, saved.getType());
        assertEquals("Title for " + type.name(), saved.getTitle());
        assertEquals("Message body", saved.getMessage());
        assertEquals("ref-123", saved.getReferenceId());
        assertFalse(saved.isRead());
        assertNull(saved.getReadAt());
        assertEquals(FIXED_NOW, saved.getCreatedAt());
        assertEquals(Map.of("source", "test", "count", 3), saved.getMetadata());

        // Mutating response metadata must not affect saved document metadata
        response.metadata().put("clientMutation", 99);
        assertFalse(saved.getMetadata().containsKey("clientMutation"));
    }

    @Test
    void createNotificationSkipsDuplicateWhenReferenceExists() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        when(repository.existsByUserIdAndTypeAndReferenceId("user-1", NotificationType.GOAL_ACHIEVED, "goal-1:2026-12-14"))
                .thenReturn(true);

        NotificationCreateCommand command = new NotificationCreateCommand(
                "user-1",
                NotificationType.GOAL_ACHIEVED,
                "Goal Achieved",
                "You hit your weekly goal!",
                "goal-1:2026-12-14",
                Map.of("goalId", "goal-1")
        );

        Optional<NotificationResponse> result = service.createNotification(command);

        assertTrue(result.isEmpty());
        verify(repository, never()).save(any(Notification.class));
    }

    @Test
    void createNotificationHandlesConcurrentDuplicateKeyExceptionIdempotently() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        when(repository.existsByUserIdAndTypeAndReferenceId("user-1", NotificationType.BADGE_UNLOCKED, "FIRST_STEP"))
                .thenReturn(false);
        when(repository.save(any(Notification.class))).thenThrow(new DuplicateKeyException("duplicate key"));

        NotificationCreateCommand command = new NotificationCreateCommand(
                "user-1",
                NotificationType.BADGE_UNLOCKED,
                "Badge Unlocked",
                "First Step unlocked!",
                "FIRST_STEP",
                null
        );

        Optional<NotificationResponse> result = service.createNotification(command);

        assertTrue(result.isEmpty());
        verify(repository).save(any(Notification.class));
    }

    @Test
    void createNotificationSkipsDedupeWhenReferenceIdIsNullOrBlank() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification doc = inv.getArgument(0);
            doc.setId("notif-blank-ref");
            return doc;
        });

        NotificationCreateCommand blankRefCommand = new NotificationCreateCommand(
                "user-1",
                NotificationType.STREAK_AT_RISK,
                "Streak at Risk",
                "Log a workout today to keep your streak!",
                "   ",
                Map.of()
        );

        Optional<NotificationResponse> blankResult = service.createNotification(blankRefCommand);
        assertTrue(blankResult.isPresent());
        assertNull(blankResult.get().referenceId());
        assertNull(blankResult.get().metadata());

        NotificationCreateCommand nullRefCommand = new NotificationCreateCommand(
                "user-1",
                NotificationType.AI_RECOMMENDATION_READY,
                "AI Plan Ready",
                "Your workout recommendation is ready.",
                null,
                null
        );

        Optional<NotificationResponse> nullResult = service.createNotification(nullRefCommand);
        assertTrue(nullResult.isPresent());
        assertNull(nullResult.get().referenceId());
        assertNull(nullResult.get().metadata());

        verify(repository, never()).existsByUserIdAndTypeAndReferenceId(any(), any(), any());
    }

    @Test
    void preDbValidationRejectsInvalidInputsWithoutTouchingRepository() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        assertThrows(IllegalArgumentException.class, () -> service.createNotification(null));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand(null, NotificationType.GOAL_ACHIEVED, "Title", "Msg", null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand("  ", NotificationType.GOAL_ACHIEVED, "Title", "Msg", null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand("user-1", null, "Title", "Msg", null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand("user-1", NotificationType.GOAL_ACHIEVED, "  ", "Msg", null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand("user-1", NotificationType.GOAL_ACHIEVED, "Title", null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.createNotification(
                new NotificationCreateCommand("user-1", NotificationType.GOAL_ACHIEVED, "Title", "  ", null, null)));

        assertThrows(IllegalArgumentException.class, () -> service.getNotifications(null, false));
        assertThrows(IllegalArgumentException.class, () -> service.getNotifications("   ", true));

        assertThrows(IllegalArgumentException.class, () -> service.markAsRead(null, "user-1"));
        assertThrows(IllegalArgumentException.class, () -> service.markAsRead("  ", "user-1"));
        assertThrows(IllegalArgumentException.class, () -> service.markAsRead("notif-1", null));
        assertThrows(IllegalArgumentException.class, () -> service.markAsRead("notif-1", "  "));

        assertThrows(IllegalArgumentException.class, () -> service.markAllAsRead(null));
        assertThrows(IllegalArgumentException.class, () -> service.markAllAsRead("  "));

        verifyNoInteractions(repository);
    }

    @Test
    void getNotificationsReturnsAllAndUnreadOnlyWithCounts() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        Notification unread = Notification.builder()
                .id("n-2")
                .userId("user-1")
                .type(NotificationType.AI_RECOMMENDATION_READY)
                .title("AI Ready")
                .message("New insight")
                .referenceId("act-2")
                .metadata(new LinkedHashMap<>(Map.of("activityId", "act-2")))
                .read(false)
                .createdAt(FIXED_NOW)
                .build();

        Notification read = Notification.builder()
                .id("n-1")
                .userId("user-1")
                .type(NotificationType.BADGE_UNLOCKED)
                .title("Badge")
                .message("Unlocked")
                .referenceId("FIRST_STEP")
                .read(true)
                .readAt(FIXED_NOW.minusHours(1))
                .createdAt(FIXED_NOW.minusHours(2))
                .build();

        when(repository.findByUserIdOrderByCreatedAtDesc("user-1")).thenReturn(Arrays.asList(unread, null, read));
        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("user-1")).thenReturn(List.of(unread));
        when(repository.countByUserIdAndReadFalse("user-1")).thenReturn(1L);

        ApiResponse<NotificationListResponse> allResponse = service.getNotifications(" user-1 ", false);
        assertTrue(allResponse.success());
        assertEquals(1L, allResponse.data().unreadCount());
        assertEquals(2, allResponse.data().notifications().size());
        assertEquals("n-2", allResponse.data().notifications().get(0).id());
        assertEquals("n-1", allResponse.data().notifications().get(1).id());

        // Mutating response metadata does not mutate entity metadata
        allResponse.data().notifications().get(0).metadata().put("mutated", true);
        assertFalse(unread.getMetadata().containsKey("mutated"));

        ApiResponse<NotificationListResponse> unreadResponse = service.getNotifications("user-1", true);
        assertTrue(unreadResponse.success());
        assertEquals(1L, unreadResponse.data().unreadCount());
        assertEquals(1, unreadResponse.data().notifications().size());
        assertEquals("n-2", unreadResponse.data().notifications().get(0).id());
        assertFalse(unreadResponse.data().notifications().get(0).read());
    }

    @Test
    void getNotificationsHandlesEmptyAndNullRepositoryLists() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        when(repository.findByUserIdOrderByCreatedAtDesc("user-1")).thenReturn(null);
        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("user-1")).thenReturn(List.of());
        when(repository.countByUserIdAndReadFalse("user-1")).thenReturn(0L);

        ApiResponse<NotificationListResponse> nullListResp = service.getNotifications("user-1", false);
        assertTrue(nullListResp.success());
        assertEquals(0L, nullListResp.data().unreadCount());
        assertTrue(nullListResp.data().notifications().isEmpty());

        ApiResponse<NotificationListResponse> emptyListResp = service.getNotifications("user-1", true);
        assertTrue(emptyListResp.success());
        assertEquals(0L, emptyListResp.data().unreadCount());
        assertTrue(emptyListResp.data().notifications().isEmpty());
    }

    @Test
    void markAsReadMarksUnreadNotificationAndIsIdempotentWhenAlreadyRead() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        Notification unread = Notification.builder()
                .id("notif-1")
                .userId("user-1")
                .type(NotificationType.STREAK_AT_RISK)
                .title("Streak")
                .message("Keep going")
                .read(false)
                .createdAt(FIXED_NOW.minusHours(3))
                .build();

        when(repository.findById("notif-1")).thenReturn(Optional.of(unread));
        when(repository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        ApiResponse<NotificationResponse> marked = service.markAsRead(" notif-1 ", " user-1 ");
        assertTrue(marked.success());
        assertEquals("Notification marked as read", marked.message());
        assertTrue(marked.data().read());
        assertEquals(FIXED_NOW, marked.data().readAt());
        verify(repository).save(unread);

        // Already read -> preserves original readAt and does not call save again
        LocalDateTime originalReadAt = FIXED_NOW.minusMinutes(30);
        Notification alreadyRead = Notification.builder()
                .id("notif-2")
                .userId("user-1")
                .type(NotificationType.GOAL_ACHIEVED)
                .title("Goal")
                .message("Done")
                .read(true)
                .readAt(originalReadAt)
                .createdAt(FIXED_NOW.minusHours(4))
                .build();

        when(repository.findById("notif-2")).thenReturn(Optional.of(alreadyRead));

        ApiResponse<NotificationResponse> idempotentResp = service.markAsRead("notif-2", "user-1");
        assertTrue(idempotentResp.success());
        assertTrue(idempotentResp.data().read());
        assertEquals(originalReadAt, idempotentResp.data().readAt());
        verify(repository, never()).save(alreadyRead);
    }

    @Test
    void markAsReadThrowsNotFoundAndAccessDenied() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        when(repository.findById("missing-id")).thenReturn(Optional.empty());
        assertThrows(NotificationNotFoundException.class, () -> service.markAsRead("missing-id", "user-1"));

        Notification otherUsersNotification = Notification.builder()
                .id("notif-other")
                .userId("owner-user")
                .type(NotificationType.BADGE_UNLOCKED)
                .title("Badge")
                .message("Unlocked")
                .read(false)
                .createdAt(FIXED_NOW)
                .build();

        when(repository.findById("notif-other")).thenReturn(Optional.of(otherUsersNotification));
        assertThrows(NotificationAccessDeniedException.class, () -> service.markAsRead("notif-other", "attacker-user"));
        verify(repository, never()).save(any(Notification.class));
    }

    @Test
    void markAllAsReadUpdatesAllUnreadAndSkipsSaveAllWhenNoneUnread() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        Notification n1 = Notification.builder()
                .id("n-1")
                .userId("user-1")
                .type(NotificationType.GOAL_ACHIEVED)
                .title("G1")
                .message("M1")
                .read(false)
                .createdAt(FIXED_NOW.minusHours(2))
                .build();
        Notification n2 = Notification.builder()
                .id("n-2")
                .userId("user-1")
                .type(NotificationType.BADGE_UNLOCKED)
                .title("B1")
                .message("M2")
                .read(false)
                .createdAt(FIXED_NOW.minusHours(1))
                .build();

        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("user-1")).thenReturn(List.of(n1, n2));

        ApiResponse<Long> updatedResp = service.markAllAsRead(" user-1 ");
        assertTrue(updatedResp.success());
        assertEquals("All notifications marked as read", updatedResp.message());
        assertEquals(2L, updatedResp.data());
        assertTrue(n1.isRead());
        assertEquals(FIXED_NOW, n1.getReadAt());
        assertTrue(n2.isRead());
        assertEquals(FIXED_NOW, n2.getReadAt());
        verify(repository).saveAll(List.of(n1, n2));

        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("user-empty")).thenReturn(List.of());
        ApiResponse<Long> emptyResp = service.markAllAsRead("user-empty");
        assertTrue(emptyResp.success());
        assertEquals("No unread notifications", emptyResp.message());
        assertEquals(0L, emptyResp.data());
        verify(repository, never()).saveAll(List.of());
    }

    @Test
    void notificationDocumentDeclaresExpectedCompoundIndexes() {
        CompoundIndexes compoundIndexes = Notification.class.getAnnotation(CompoundIndexes.class);
        assertNotNull(compoundIndexes);

        CompoundIndex[] indexes = compoundIndexes.value();
        assertEquals(3, indexes.length);

        CompoundIndex userCreated = Arrays.stream(indexes)
                .filter(idx -> "idx_notification_user_created".equals(idx.name()))
                .findFirst()
                .orElseThrow();
        assertEquals("{'userId': 1, 'createdAt': -1}", userCreated.def());
        assertFalse(userCreated.unique());
        assertFalse(userCreated.sparse());

        CompoundIndex userReadCreated = Arrays.stream(indexes)
                .filter(idx -> "idx_notification_user_read_created".equals(idx.name()))
                .findFirst()
                .orElseThrow();
        assertEquals("{'userId': 1, 'read': 1, 'createdAt': -1}", userReadCreated.def());
        assertFalse(userReadCreated.unique());
        assertFalse(userReadCreated.sparse());

        CompoundIndex dedupe = Arrays.stream(indexes)
                .filter(idx -> "idx_notification_dedupe".equals(idx.name()))
                .findFirst()
                .orElseThrow();
        assertEquals("{'userId': 1, 'type': 1, 'referenceId': 1}", dedupe.def());
        assertTrue(dedupe.unique());
        assertFalse(dedupe.sparse());
        assertEquals("{'referenceId': {'$type': 'string'}}", dedupe.partialFilter());

        var conversions = new org.springframework.data.mongodb.core.convert.MongoCustomConversions(List.of());
        var mappingContext = new org.springframework.data.mongodb.core.mapping.MongoMappingContext();
        mappingContext.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        var resolver = new org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver(mappingContext);
        var resolvedIndexes = new java.util.ArrayList<org.springframework.data.mongodb.core.index.IndexDefinition>();
        resolver.resolveIndexFor(Notification.class).forEach(resolvedIndexes::add);
        var resolvedDedupe = resolvedIndexes.stream()
                .filter(def -> "idx_notification_dedupe".equals(def.getIndexOptions().getString("name")))
                .findFirst()
                .orElseThrow();
        assertTrue(resolvedDedupe.getIndexOptions().getBoolean("unique", false));
        assertFalse(resolvedDedupe.getIndexOptions().getBoolean("sparse", false));
        org.bson.Document partial = resolvedDedupe.getIndexOptions().get("partialFilterExpression", org.bson.Document.class);
        assertNotNull(partial);
        assertEquals("string", partial.get("referenceId", org.bson.Document.class).getString("$type"));
    }

    @Test
    void handlesEdgeCasesAndExceptionHandlerMappings() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = createService(repository);

        NotificationService defaultClockService = new NotificationService(repository);
        assertThrows(IllegalArgumentException.class, () -> defaultClockService.createNotification(
                new NotificationCreateCommand("user-1", NotificationType.BADGE_UNLOCKED, null, "msg", null, null)));

        // Metadata map with only null key normalizes to null
        java.util.Map<String, Object> nullKeyOnly = new java.util.HashMap<>();
        nullKeyOnly.put(null, "ignored");
        when(repository.save(org.mockito.ArgumentMatchers.any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId("n-edge");
            return n;
        });
        var saved = service.createNotification(new NotificationCreateCommand(
                "user-1", NotificationType.STREAK_AT_RISK, "Keep going", "Log today", null, nullKeyOnly));
        assertTrue(saved.isPresent());
        org.junit.jupiter.api.Assertions.assertNull(saved.get().metadata());

        // Persisted notification with null userId denies access cleanly without NPE
        Notification orphan = Notification.builder().id("n-orphan").userId(null).read(false).build();
        when(repository.findById("n-orphan")).thenReturn(java.util.Optional.of(orphan));
        assertThrows(NotificationAccessDeniedException.class, () -> service.markAsRead("n-orphan", "user-1"));

        // markAllAsRead handles null repo list and null/already-read elements safely
        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("null-user")).thenReturn(null);
        assertEquals(0L, service.markAllAsRead("null-user").data());
        java.util.List<Notification> mixed = new java.util.ArrayList<>();
        mixed.add(null);
        mixed.add(Notification.builder().id("already").userId("mixed-user").read(true).build());
        when(repository.findByUserIdAndReadFalseOrderByCreatedAtDesc("mixed-user")).thenReturn(mixed);
        assertEquals(0L, service.markAllAsRead("mixed-user").data());

        // ActivityExceptionHandler 404 & 403 mappings for notification exceptions
        var handler = new com.fitness.activity_service.controller.ActivityExceptionHandler();
        var notFoundResp = handler.handleNotificationNotFound(new NotificationNotFoundException());
        assertEquals(404, notFoundResp.getStatusCode().value());
        assertFalse(notFoundResp.getBody().success());
        var deniedResp = handler.handleNotificationAccessDenied(new NotificationAccessDeniedException());
        assertEquals(403, deniedResp.getStatusCode().value());
        assertFalse(deniedResp.getBody().success());
    }
}
