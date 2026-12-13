package com.fitness.user_service.application.exceptions;

public class BodyMetricAccessDeniedException extends RuntimeException {
    public BodyMetricAccessDeniedException() {
        super("Access denied to body metric log");
    }
}
