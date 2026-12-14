package com.fitness.activity_service.application.exceptions;

public class NotificationAccessDeniedException extends RuntimeException {
    public NotificationAccessDeniedException() {
        super("Access denied to notification");
    }

    public NotificationAccessDeniedException(String message) {
        super(message);
    }
}
