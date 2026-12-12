package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.common.api.ApiResponse;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/activities")
@AllArgsConstructor
public class ActivityController {

    private final ActivityInterface activityService;

    @PostMapping
    public ResponseEntity<ApiResponse<ActivityResponse>> trackActivity(
            @Valid @RequestBody ActivityRequest request,
            @RequestHeader("X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        request.setUserId(userId.trim());

        ApiResponse<ActivityResponse> response = activityService.trackActivity(request);
        if (!response.success()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ActivityResponse>>> getUserTrack(
            @RequestHeader("X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.getUserTrack(userId.trim()));
    }

    @GetMapping("/{activityId}")
    public ResponseEntity<ApiResponse<ActivityResponse>> getActivityById(
            @PathVariable("activityId") String activityId,
            @RequestHeader("X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.getActivityById(activityId, userId.trim()));
    }

    @PutMapping("/{activityId}")
    public ResponseEntity<ApiResponse<ActivityResponse>> updateActivity(
            @PathVariable("activityId") String activityId,
            @Valid @RequestBody ActivityUpdateRequest request,
            @RequestHeader("X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.updateActivity(activityId, userId.trim(), request));
    }

    @DeleteMapping("/{activityId}")
    public ResponseEntity<ApiResponse<Void>> deleteActivity(
            @PathVariable("activityId") String activityId,
            @RequestHeader("X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.deleteActivity(activityId, userId.trim()));
    }
}
