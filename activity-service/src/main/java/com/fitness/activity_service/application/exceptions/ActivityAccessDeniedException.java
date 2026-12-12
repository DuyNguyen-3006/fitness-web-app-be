package com.fitness.activity_service.application.exceptions;

public class ActivityAccessDeniedException extends RuntimeException {
    public ActivityAccessDeniedException() {
        super("Access denied to activity");
    }

    public ActivityAccessDeniedException(String message) {
        super(message);
    }
}
