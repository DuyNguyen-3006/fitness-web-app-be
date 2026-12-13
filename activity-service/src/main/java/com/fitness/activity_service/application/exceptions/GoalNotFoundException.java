package com.fitness.activity_service.application.exceptions;

public class GoalNotFoundException extends RuntimeException {
    public GoalNotFoundException() {
        super("Workout goal not found");
    }

    public GoalNotFoundException(String message) {
        super(message);
    }
}
