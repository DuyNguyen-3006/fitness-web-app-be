package com.fitness.activity_service.application.dto.stats;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PersonalRecordMetric<T extends Number>(
        String activityId,
        T value,
        LocalDate achievedDate,
        LocalDateTime startTime
) {
}
