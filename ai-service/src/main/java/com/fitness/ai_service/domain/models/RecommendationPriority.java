package com.fitness.ai_service.domain.models;

import java.util.Locale;

public enum RecommendationPriority {
    HIGH,
    MEDIUM,
    LOW;

    public static RecommendationPriority fromString(String value) {
        if (value == null || value.isBlank()) {
            return MEDIUM;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "HIGH" -> HIGH;
            case "LOW" -> LOW;
            case "MEDIUM" -> MEDIUM;
            default -> MEDIUM;
        };
    }
}
