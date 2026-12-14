package com.fitness.activity_service.domain.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.Map;

@Document(collection = "notifications")
@CompoundIndexes({
        @CompoundIndex(name = "idx_notification_user_created", def = "{'userId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "idx_notification_user_read_created", def = "{'userId': 1, 'read': 1, 'createdAt': -1}"),
        @CompoundIndex(
                name = "idx_notification_dedupe",
                def = "{'userId': 1, 'type': 1, 'referenceId': 1}",
                unique = true,
                partialFilter = "{'referenceId': {'$type': 'string'}}"
        )
})
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Notification {

    @Id
    private String id;

    private String userId;
    private NotificationType type;
    private String title;
    private String message;
    private String referenceId;
    private Map<String, Object> metadata;

    @Builder.Default
    private boolean read = false;

    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}
