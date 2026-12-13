package com.fitness.user_service.application.dto.fitness;

import com.fitness.user_service.domain.models.FitnessLevel;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import lombok.Data;

import java.time.LocalDate;

@Data
public class FitnessProfileRequest {

    @NotNull(message = "Height is required")
    @DecimalMin(value = "50.0", message = "Height must be at least 50 cm")
    @DecimalMax(value = "300.0", message = "Height must be at most 300 cm")
    private Double heightCm;

    @NotNull(message = "Weight is required")
    @DecimalMin(value = "20.0", message = "Weight must be at least 20 kg")
    @DecimalMax(value = "500.0", message = "Weight must be at most 500 kg")
    private Double weightKg;

    @DecimalMin(value = "20.0", message = "Target weight must be at least 20 kg")
    @DecimalMax(value = "500.0", message = "Target weight must be at most 500 kg")
    private Double targetWeightKg;

    @NotNull(message = "Date of birth is required")
    @Past(message = "Date of birth must be in the past")
    private LocalDate dateOfBirth;

    @NotNull(message = "Gender is required")
    private Gender gender;

    @NotNull(message = "Fitness level is required")
    private FitnessLevel fitnessLevel;

    @NotNull(message = "Primary goal is required")
    private PrimaryGoal primaryGoal;

    @NotNull(message = "Weekly availability days is required")
    @Min(value = 1, message = "Weekly availability must be between 1 and 7 days")
    @Max(value = 7, message = "Weekly availability must be between 1 and 7 days")
    private Integer weeklyAvailabilityDays;
}
