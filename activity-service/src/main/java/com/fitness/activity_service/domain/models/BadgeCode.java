package com.fitness.activity_service.domain.models;

public enum BadgeCode {
    FIRST_WORKOUT("First Step", "Complete your first workout", "SESSIONS", 1),
    WORKOUTS_10("Dedicated 10", "Complete 10 workouts", "SESSIONS", 10),
    WORKOUTS_50("Fitness Veteran", "Complete 50 workouts", "SESSIONS", 50),
    STREAK_3("3-Day Spark", "Maintain a 3-day workout streak", "STREAK", 3),
    STREAK_7("Week Warrior", "Maintain a 7-day workout streak", "STREAK", 7),
    STREAK_30("Monthly Unstoppable", "Maintain a 30-day workout streak", "STREAK", 30),
    CALORIES_1000("Calorie Crusher", "Burn 1,000 total calories", "CALORIES", 1000),
    CALORIES_10000("Furnace Mode", "Burn 10,000 total calories", "CALORIES", 10000),
    DURATION_600("10-Hour Club", "Log 600 total active minutes", "DURATION", 600),
    VARIETY_3("All-Rounder", "Try at least 3 different activity types", "VARIETY", 3);

    private final String title;
    private final String description;
    private final String category;
    private final int threshold;

    BadgeCode(String title, String description, String category, int threshold) {
        this.title = title;
        this.description = description;
        this.category = category;
        this.threshold = threshold;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public int getThreshold() {
        return threshold;
    }
}
