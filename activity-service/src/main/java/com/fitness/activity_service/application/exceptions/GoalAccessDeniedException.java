package com.fitness.activity_service.application.exceptions;

public class GoalAccessDeniedException extends RuntimeException {
    public GoalAccessDeniedException() {
        super("Access denied to workout goal");
    }

    public GoalAccessDeniedException(String message) {
        super(message);
    }
}
