package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalRequest;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalResponse;
import com.fitness.activity_service.application.interfaces.WorkoutGoalInterface;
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
@RequestMapping("/api/goals")
@RequiredArgsConstructor
public class WorkoutGoalController {

    private final WorkoutGoalInterface workoutGoalService;

    @GetMapping("/current-progress")
    public ResponseEntity<ApiResponse<List<GoalProgressResponse>>> getCurrentProgress(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutGoalService.getCurrentProgress(userId.trim(), timezone));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<WorkoutGoalResponse>> createGoal(
            @RequestHeader(name = "X-User-ID") String userId,
            @Valid @RequestBody WorkoutGoalRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutGoalService.createGoal(userId.trim(), request));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<WorkoutGoalResponse>>> getGoals(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutGoalService.getGoals(userId.trim(), activeOnly));
    }

    @PutMapping("/{goalId}")
    public ResponseEntity<ApiResponse<WorkoutGoalResponse>> updateGoal(
            @PathVariable(name = "goalId") String goalId,
            @RequestHeader(name = "X-User-ID") String userId,
            @Valid @RequestBody WorkoutGoalRequest request
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutGoalService.updateGoal(goalId, userId.trim(), request));
    }

    @DeleteMapping("/{goalId}")
    public ResponseEntity<ApiResponse<Void>> deleteGoal(
            @PathVariable(name = "goalId") String goalId,
            @RequestHeader(name = "X-User-ID") String userId
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(workoutGoalService.deleteGoal(goalId, userId.trim()));
    }
}
