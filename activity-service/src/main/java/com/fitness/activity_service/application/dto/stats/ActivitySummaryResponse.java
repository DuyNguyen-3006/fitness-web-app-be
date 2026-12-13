package com.fitness.activity_service.application.dto.stats;

import com.fitness.activity_service.domain.models.ActivityType;

import java.time.LocalDate;
import java.util.Map;

public record ActivitySummaryResponse(
        String period,
        String timezone,
        LocalDate fromDate,
        LocalDate toDate,
        long totalActivities,
        int totalDurationMinutes,
        int totalCaloriesBurned,
        double avgDurationMinutes,
        double avgCaloriesBurned,
        int activeDays,
        ActivityType favoriteType,
        Map<ActivityType, ActivityTypeBreakdown> byType
) {
}
