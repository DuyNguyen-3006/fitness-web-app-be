package com.fitness.user_service.application.dto.fitness;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class BodyMetricLogRequest {

    @NotNull(message = "Weight is required")
    @DecimalMin(value = "20.0", message = "Weight must be at least 20 kg")
    @DecimalMax(value = "500.0", message = "Weight must be at most 500 kg")
    private Double weightKg;

    @DecimalMin(value = "1.0", message = "Body fat percentage must be between 1 and 70")
    @DecimalMax(value = "70.0", message = "Body fat percentage must be between 1 and 70")
    private Double bodyFatPercentage;

    @DecimalMin(value = "5.0", message = "Muscle mass must be between 5 and 250 kg")
    @DecimalMax(value = "250.0", message = "Muscle mass must be between 5 and 250 kg")
    private Double muscleMassKg;

    @DecimalMin(value = "30.0", message = "Waist measurement must be between 30 and 300 cm")
    @DecimalMax(value = "300.0", message = "Waist measurement must be between 30 and 300 cm")
    private Double waistCm;

    @DecimalMin(value = "30.0", message = "Chest measurement must be between 30 and 300 cm")
    @DecimalMax(value = "300.0", message = "Chest measurement must be between 30 and 300 cm")
    private Double chestCm;

    @DecimalMin(value = "30.0", message = "Hip measurement must be between 30 and 300 cm")
    @DecimalMax(value = "300.0", message = "Hip measurement must be between 30 and 300 cm")
    private Double hipCm;

    @Size(max = 500, message = "Note must be at most 500 characters")
    private String note;

    private LocalDate recordedDate;
}
