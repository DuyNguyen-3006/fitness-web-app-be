package com.fitness.user_service.domain.models;

public enum FitnessLevel {
    SEDENTARY(1.2),
    LIGHT(1.375),
    MODERATE(1.55),
    ACTIVE(1.725),
    VERY_ACTIVE(1.9);

    private final double activityMultiplier;

    FitnessLevel(double activityMultiplier) {
        this.activityMultiplier = activityMultiplier;
    }

    public double getActivityMultiplier() {
        return activityMultiplier;
    }
}
