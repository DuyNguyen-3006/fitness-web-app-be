package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.RecommendationResponse;
import com.fitness.ai_service.application.exceptions.RecommendationAccessDeniedException;
import com.fitness.ai_service.application.exceptions.RecommendationNotFoundException;
import com.fitness.ai_service.application.interfaces.RecommendationInterface;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import com.fitness.common.api.ApiResponse;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RecommendationService implements RecommendationInterface {
    private final RecommendationRepository recommendationRepository;

    public RecommendationService(RecommendationRepository recommendationRepository) {
        this.recommendationRepository = recommendationRepository;
    }

    @Override
    public ApiResponse<List<RecommendationResponse>> getUserRecommendation(String userId, String requesterUserId) {
        if (requesterUserId == null || requesterUserId.isBlank() || !requesterUserId.equals(userId)) {
            throw new RecommendationAccessDeniedException();
        }
        List<RecommendationResponse> recommendations = recommendationRepository
                .findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
        return ApiResponse.success(recommendations);
    }

    @Override
    public ApiResponse<RecommendationResponse> getServiceRecommendation(String activityId, String requesterUserId) {
        Recommendation recommendation = recommendationRepository
                .findFirstByActivityIdOrderByCreatedAtDesc(activityId)
                .orElseThrow(() -> new RecommendationNotFoundException(activityId));
        if (requesterUserId == null
                || requesterUserId.isBlank()
                || !requesterUserId.equals(recommendation.getUserId())) {
            throw new RecommendationAccessDeniedException();
        }
        return ApiResponse.success(toResponse(recommendation));
    }

    private RecommendationResponse toResponse(Recommendation recommendation) {
        return new RecommendationResponse(
                recommendation.getId(),
                recommendation.getUserId(),
                recommendation.getActivityId(),
                recommendation.getActivityType(),
                recommendation.getRecommendation(),
                recommendation.getImprovements(),
                recommendation.getSuggestions(),
                recommendation.getSafety(),
                recommendation.getCreatedAt(),
                resolveStatus(recommendation),
                recommendation.getErrorMessage(),
                recommendation.getTokenCount()
        );
    }

    private RecommendationStatus resolveStatus(Recommendation recommendation) {
        if (recommendation.getStatus() != null) {
            return recommendation.getStatus();
        }
        if (recommendation.getErrorMessage() != null && !recommendation.getErrorMessage().isBlank()) {
            return RecommendationStatus.FAILED;
        }
        return RecommendationStatus.COMPLETED;
    }
}
