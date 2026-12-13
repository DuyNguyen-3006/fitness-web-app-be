package com.fitness.activity_service.application.dto.stats;

import java.time.LocalDate;

public record TimeseriesPoint(
        String label,
        LocalDate bucketStart,
        LocalDate bucketEnd,
        long count,
        int totalDurationMinutes,
        int totalCaloriesBurned
) {
}
