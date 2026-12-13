package com.fitness.activity_service.application.dto.activity;

import java.util.List;

public record ActivityPageResponse(
        List<ActivityResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {
}
