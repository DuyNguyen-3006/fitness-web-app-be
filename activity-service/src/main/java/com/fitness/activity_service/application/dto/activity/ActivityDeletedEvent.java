package com.fitness.activity_service.application.dto.activity;

public record ActivityDeletedEvent(String activityId, String userId) {
}
