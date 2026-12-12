package com.fitness.ai_service.application.exceptions;

public class RecommendationNotFoundException extends RuntimeException {
    public RecommendationNotFoundException(String activityId) {
        super("Recommendation not found for activity ID: " + activityId);
    }
}
