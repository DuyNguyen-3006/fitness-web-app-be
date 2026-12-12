package com.fitness.ai_service.application.exceptions;

public class RecommendationAccessDeniedException extends RuntimeException {
    public RecommendationAccessDeniedException() {
        super("Access denied to recommendation");
    }

    public RecommendationAccessDeniedException(String message) {
        super(message);
    }
}
