package com.fitness.ai_service.application.dto;

import java.time.LocalDateTime;
import java.util.List;

public record GeneratedRecommendationResponse(
        String activityId,
        String userId,
        String activityType,
        String recommendation,
        List<String> improvements,
        List<String> suggestions,
        List<String> safety,
        LocalDateTime createdAt,
        Integer totalTokenCount
) {
}
