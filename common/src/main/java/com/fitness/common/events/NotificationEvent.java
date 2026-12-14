package com.fitness.common.events;

import java.util.Map;

public record NotificationEvent(
        String userId,
        String type,
        String title,
        String message,
        String referenceId,
        Map<String, Object> metadata
) {
}
