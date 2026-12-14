package com.fitness.activity_service.application.interfaces;

import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.template.StartTemplateLogRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateResponse;
import com.fitness.common.api.ApiResponse;

import java.util.List;

public interface WorkoutTemplateInterface {
    ApiResponse<List<WorkoutTemplateResponse>> getTemplates(String userId, String scope, String type);

    ApiResponse<WorkoutTemplateResponse> getTemplateById(String templateId, String userId);

    ApiResponse<WorkoutTemplateResponse> createTemplate(String userId, WorkoutTemplateRequest request);

    ApiResponse<WorkoutTemplateResponse> updateTemplate(String templateId, String userId, WorkoutTemplateRequest request);

    ApiResponse<Void> deleteTemplate(String templateId, String userId);

    ApiResponse<ActivityResponse> startLogFromTemplate(
            String templateId,
            String userId,
            StartTemplateLogRequest overrideRequest
    );
}
