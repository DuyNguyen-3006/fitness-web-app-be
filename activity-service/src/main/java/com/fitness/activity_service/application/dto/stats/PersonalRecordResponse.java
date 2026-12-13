package com.fitness.activity_service.application.dto.stats;

import com.fitness.activity_service.domain.models.ActivityType;

public record PersonalRecordResponse(
        ActivityType type,
        long totalSessions,
        PersonalRecordMetric<Integer> longestDuration,
        PersonalRecordMetric<Integer> highestCalories,
        PersonalRecordMetric<Double> highestDistanceKm
) {
}
