package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.achievement.AchievementsResponse;
import com.fitness.activity_service.application.interfaces.AchievementInterface;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/achievements")
@RequiredArgsConstructor
public class AchievementController {

    private final AchievementInterface achievementService;

    @GetMapping
    public ResponseEntity<ApiResponse<AchievementsResponse>> getAchievements(
            @RequestHeader(name = "X-User-ID") String userId,
            @RequestParam(name = "timezone", defaultValue = "UTC") String timezone
    ) {
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("X-User-ID header is required"));
        }
        return ResponseEntity.ok(achievementService.getAchievements(userId.trim(), timezone));
    }
}
