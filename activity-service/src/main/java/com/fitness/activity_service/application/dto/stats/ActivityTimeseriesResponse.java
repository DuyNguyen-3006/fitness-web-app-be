package com.fitness.activity_service.application.dto.stats;

import java.time.LocalDate;
import java.util.List;

public record ActivityTimeseriesResponse(
        String granularity,
        String timezone,
        LocalDate from,
        LocalDate to,
        List<TimeseriesPoint> points
) {
}
