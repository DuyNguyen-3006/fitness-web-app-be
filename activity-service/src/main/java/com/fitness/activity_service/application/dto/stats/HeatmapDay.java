package com.fitness.activity_service.application.dto.stats;

import java.time.LocalDate;

public record HeatmapDay(
        LocalDate date,
        int count,
        int totalDurationMinutes,
        int totalCaloriesBurned,
        int intensityLevel
) {
}
