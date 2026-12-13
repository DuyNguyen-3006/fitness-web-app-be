package com.fitness.activity_service.application.dto.stats;

public record ActivityTypeBreakdown(
        long count,
        int totalDurationMinutes,
        int totalCaloriesBurned
) {
}
