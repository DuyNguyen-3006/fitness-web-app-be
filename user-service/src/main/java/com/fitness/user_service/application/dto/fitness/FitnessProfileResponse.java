package com.fitness.user_service.application.dto.fitness;

import com.fitness.user_service.domain.models.FitnessLevel;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record FitnessProfileResponse(
        String id,
        String userId,
        Double heightCm,
        Double weightKg,
        Double targetWeightKg,
        LocalDate dateOfBirth,
        int age,
        Gender gender,
        FitnessLevel fitnessLevel,
        PrimaryGoal primaryGoal,
        Integer weeklyAvailabilityDays,
        double bmi,
        String bmiCategory,
        double bmr,
        double tdee,
        double recommendedDailyCalories,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
