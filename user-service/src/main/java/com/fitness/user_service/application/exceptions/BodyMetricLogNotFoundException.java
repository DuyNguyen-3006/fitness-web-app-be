package com.fitness.user_service.application.exceptions;

public class BodyMetricLogNotFoundException extends RuntimeException {
    public BodyMetricLogNotFoundException() {
        super("Body metric log not found");
    }
}
