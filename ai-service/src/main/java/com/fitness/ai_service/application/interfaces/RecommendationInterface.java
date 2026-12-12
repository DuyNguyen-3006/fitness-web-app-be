package com.fitness.ai_service.application.interfaces;

import com.fitness.ai_service.application.dto.RecommendationResponse;
import com.fitness.common.api.ApiResponse;

import java.util.List;

public interface RecommendationInterface {
    ApiResponse<List<RecommendationResponse>> getUserRecommendation(String userId, String requesterUserId);

    ApiResponse<RecommendationResponse> getServiceRecommendation(String activityId, String requesterUserId);
}
