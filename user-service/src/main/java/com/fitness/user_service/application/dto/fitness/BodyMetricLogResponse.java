package com.fitness.user_service.application.dto.fitness;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record BodyMetricLogResponse(
        String id,
        String userId,
        Double weightKg,
        Double bodyFatPercentage,
        Double muscleMassKg,
        Double waistCm,
        Double chestCm,
        Double hipCm,
        Double bmi,
        String note,
        LocalDate recordedDate,
        LocalDateTime createdAt
) {
}
