package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.template.StartTemplateLogRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateResponse;
import com.fitness.activity_service.application.interfaces.WorkoutTemplateInterface;
import com.fitness.common.api.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/templates")
@RequiredArgsConstructor
public class WorkoutTemplateController {

    private final WorkoutTemplateInterface workoutTemplateService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<WorkoutTemplateResponse>>> getTemplates(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "scope", defaultValue = "all") String scope,
            @RequestParam(name = "type", required = false) String type
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutTemplateService.getTemplates(userId.trim(), scope, type));
    }

    @GetMapping("/{templateId}")
    public ResponseEntity<ApiResponse<WorkoutTemplateResponse>> getTemplateById(
            @RequestHeader(name = "X-User-ID") String userId,
            @PathVariable(name = "templateId") String templateId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutTemplateService.getTemplateById(templateId, userId.trim()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<WorkoutTemplateResponse>> createTemplate(
            @RequestHeader(name = "X-User-ID") String userId,
            @Valid @RequestBody WorkoutTemplateRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutTemplateService.createTemplate(userId.trim(), request));
    }

    @PutMapping("/{templateId}")
    public ResponseEntity<ApiResponse<WorkoutTemplateResponse>> updateTemplate(
            @RequestHeader(name = "X-User-ID") String userId,
            @PathVariable(name = "templateId") String templateId,
            @Valid @RequestBody WorkoutTemplateRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutTemplateService.updateTemplate(templateId, userId.trim(), request));
    }

    @DeleteMapping("/{templateId}")
    public ResponseEntity<ApiResponse<Void>> deleteTemplate(
            @RequestHeader(name = "X-User-ID") String userId,
            @PathVariable(name = "templateId") String templateId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutTemplateService.deleteTemplate(templateId, userId.trim()));
    }

    @PostMapping("/{templateId}/start-log")
    public ResponseEntity<ApiResponse<ActivityResponse>> startLogFromTemplate(
            @RequestHeader(name = "X-User-ID") String userId,
            @PathVariable(name = "templateId") String templateId,
            @Valid @RequestBody(required = false) StartTemplateLogRequest overrideRequest
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        ApiResponse<ActivityResponse> response = workoutTemplateService.startLogFromTemplate(
                templateId, userId.trim(), overrideRequest);
        if (response == null || !response.success()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
