package com.fitness.activity_service.application.dto.activity;

import java.time.LocalDate;

public record ActivityFilterRequest(
        Integer page,
        Integer size,
        String sort,
        String type,
        LocalDate from,
        LocalDate to,
        String keyword
) {
}
