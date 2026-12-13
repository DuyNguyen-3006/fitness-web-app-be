package com.fitness.user_service.application.exceptions;

public class FitnessProfileNotFoundException extends RuntimeException {
    public FitnessProfileNotFoundException() {
        super("Fitness profile not found");
    }
}
