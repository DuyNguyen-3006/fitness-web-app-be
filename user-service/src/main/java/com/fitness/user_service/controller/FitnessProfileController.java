package com.fitness.user_service.controller;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogRequest;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogResponse;
import com.fitness.user_service.application.dto.fitness.FitnessProfileRequest;
import com.fitness.user_service.application.dto.fitness.FitnessProfileResponse;
import com.fitness.user_service.application.interfaces.FitnessProfileInterface;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class FitnessProfileController {

    private final FitnessProfileInterface fitnessProfileService;

    @GetMapping("/me/fitness-profile")
    public ResponseEntity<ApiResponse<FitnessProfileResponse>> getMyFitnessProfile(
            @RequestHeader(name = "X-User-ID") String userId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(fitnessProfileService.getMyFitnessProfile(userId));
    }

    @PutMapping("/me/fitness-profile")
    public ResponseEntity<ApiResponse<FitnessProfileResponse>> upsertMyFitnessProfile(
            @RequestHeader(name = "X-User-ID") String userId,
            @Valid @RequestBody FitnessProfileRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(fitnessProfileService.upsertMyFitnessProfile(userId, request));
    }

    @GetMapping("/internal/{userId}/fitness-profile")
    public ResponseEntity<ApiResponse<FitnessProfileResponse>> getFitnessProfileForInternal(
            @PathVariable(name = "userId") String userId,
            @RequestHeader(name = "X-User-ID", required = false) String callerUserId
    ) {
        if (callerUserId != null && !callerUserId.isBlank()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Internal endpoint cannot be called via external user context"));
        }
        return ResponseEntity.ok(fitnessProfileService.getFitnessProfileForInternal(userId));
    }

    @PostMapping("/me/body-metrics")
    public ResponseEntity<ApiResponse<BodyMetricLogResponse>> logBodyMetric(
            @RequestHeader(name = "X-User-ID") String userId,
            @Valid @RequestBody BodyMetricLogRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(fitnessProfileService.logBodyMetric(userId, request));
    }

    @GetMapping("/me/body-metrics")
    public ResponseEntity<ApiResponse<List<BodyMetricLogResponse>>> getBodyMetrics(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(fitnessProfileService.getBodyMetrics(userId, from, to));
    }

    @DeleteMapping("/me/body-metrics/{logId}")
    public ResponseEntity<ApiResponse<Void>> deleteBodyMetric(
            @RequestHeader(name = "X-User-ID") String userId,
            @PathVariable(name = "logId") String logId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(fitnessProfileService.deleteBodyMetric(userId, logId));
    }
}
