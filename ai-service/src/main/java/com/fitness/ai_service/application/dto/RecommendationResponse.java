package com.fitness.ai_service.application.dto;

import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationStatus;

import java.time.LocalDateTime;
import java.util.List;

public record RecommendationResponse(
        String id,
        String userId,
        String activityId,
        String activityType,
        String recommendation,
        List<RecommendationItem> improvements,
        List<RecommendationItem> suggestions,
        List<String> safety,
        LocalDateTime createdAt,
        RecommendationStatus status,
        String errorMessage,
        Integer tokenCount
) {
}
