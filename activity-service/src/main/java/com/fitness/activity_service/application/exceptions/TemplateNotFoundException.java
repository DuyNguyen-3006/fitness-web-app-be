package com.fitness.activity_service.application.exceptions;

public class TemplateNotFoundException extends RuntimeException {
    public TemplateNotFoundException() {
        super("Workout template not found");
    }

    public TemplateNotFoundException(String message) {
        super(message);
    }
}
