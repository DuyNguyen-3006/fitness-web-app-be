package com.fitness.activity_service.application.exceptions;

public class TemplateAccessDeniedException extends RuntimeException {
    public TemplateAccessDeniedException() {
        super("Access denied to workout template");
    }

    public TemplateAccessDeniedException(String message) {
        super(message);
    }
}
