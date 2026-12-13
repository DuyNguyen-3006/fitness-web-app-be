package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityFilterRequest;
import com.fitness.activity_service.application.dto.activity.ActivityPageResponse;
import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.common.api.ApiResponse;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/activities")
@AllArgsConstructor
public class ActivityController {

    private final ActivityInterface activityService;

    @PostMapping
    public ResponseEntity<ApiResponse<ActivityResponse>> trackActivity(
            @Valid @RequestBody ActivityRequest request,
            @RequestHeader(name = "X-User-ID") String userId) {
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
    public ResponseEntity<ApiResponse<ActivityPageResponse>> getUserTrack(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "keyword", required = false) String keyword) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        ActivityFilterRequest filter = new ActivityFilterRequest(page, size, sort, type, from, to, keyword);
        return ResponseEntity.ok(activityService.getUserActivities(userId.trim(), filter));
    }

    @GetMapping("/export")
    public ResponseEntity<String> exportActivities(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "format", defaultValue = "csv") String format,
            @RequestParam(name = "sort", required = false) String sort,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "keyword", required = false) String keyword) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        ActivityFilterRequest filter = new ActivityFilterRequest(null, null, sort, type, from, to, keyword);
        String csv = activityService.exportActivitiesCsv(userId.trim(), format, filter);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"activities.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }

    @GetMapping("/{activityId}")
    public ResponseEntity<ApiResponse<ActivityResponse>> getActivityById(
            @PathVariable("activityId") String activityId,
            @RequestHeader(name = "X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.getActivityById(activityId, userId.trim()));
    }

    @PutMapping("/{activityId}")
    public ResponseEntity<ApiResponse<ActivityResponse>> updateActivity(
            @PathVariable("activityId") String activityId,
            @Valid @RequestBody ActivityUpdateRequest request,
            @RequestHeader(name = "X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.updateActivity(activityId, userId.trim(), request));
    }

    @DeleteMapping("/{activityId}")
    public ResponseEntity<ApiResponse<Void>> deleteActivity(
            @PathVariable("activityId") String activityId,
            @RequestHeader(name = "X-User-ID") String userId) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityService.deleteActivity(activityId, userId.trim()));
    }
}
