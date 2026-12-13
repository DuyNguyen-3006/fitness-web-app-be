package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.stats.ActivityStreakResponse;
import com.fitness.activity_service.application.dto.stats.ActivitySummaryResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTimeseriesResponse;
import com.fitness.activity_service.application.dto.stats.PersonalRecordResponse;
import com.fitness.activity_service.application.interfaces.ActivityStatsInterface;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/activities/stats")
@RequiredArgsConstructor
public class ActivityStatsController {

    private final ActivityStatsInterface activityStatsService;

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<ActivitySummaryResponse>> getSummary(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(name = "period", defaultValue = "30d") String period,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityStatsService.getSummary(userId.trim(), period, timezone));
    }

    @GetMapping("/timeseries")
    public ResponseEntity<ApiResponse<ActivityTimeseriesResponse>> getTimeseries(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(name = "granularity", defaultValue = "daily") String granularity,
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(
                activityStatsService.getTimeseries(userId.trim(), granularity, from, to, timezone));
    }

    @GetMapping("/streak")
    public ResponseEntity<ApiResponse<ActivityStreakResponse>> getStreak(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityStatsService.getStreak(userId.trim(), timezone));
    }

    @GetMapping("/personal-records")
    public ResponseEntity<ApiResponse<List<PersonalRecordResponse>>> getPersonalRecords(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(activityStatsService.getPersonalRecords(userId.trim(), timezone));
    }
}
