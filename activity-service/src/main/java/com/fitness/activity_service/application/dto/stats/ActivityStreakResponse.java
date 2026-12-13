package com.fitness.activity_service.application.dto.stats;

import java.time.LocalDate;
import java.util.List;

public record ActivityStreakResponse(
        String timezone,
        int currentStreak,
        int longestStreak,
        int activeDaysThisWeek,
        boolean activeToday,
        LocalDate lastActiveDate,
        List<HeatmapDay> heatmap
) {
}
