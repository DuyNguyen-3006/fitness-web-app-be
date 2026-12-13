package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.achievement.AchievementsResponse;
import com.fitness.activity_service.application.dto.achievement.BadgeMilestoneResponse;
import com.fitness.activity_service.application.dto.achievement.UnlockedBadgeResponse;
import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalRequest;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalResponse;
import com.fitness.activity_service.application.exceptions.GoalAccessDeniedException;
import com.fitness.activity_service.application.exceptions.GoalNotFoundException;
import com.fitness.activity_service.application.interfaces.AchievementInterface;
import com.fitness.activity_service.application.interfaces.WorkoutGoalInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkoutGoalAndAchievementControllerTest {

    private WorkoutGoalInterface goalService;
    private AchievementInterface achievementService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        goalService = mock(WorkoutGoalInterface.class);
        achievementService = mock(AchievementInterface.class);
        mvc = MockMvcBuilders
                .standaloneSetup(
                        new WorkoutGoalController(goalService),
                        new AchievementController(achievementService)
                )
                .setControllerAdvice(new ActivityExceptionHandler())
                .build();
    }

    @Test
    void goalCrudAndProgressEndpointsReturnExpectedEnvelopesAndDoNotCollide() throws Exception {
        WorkoutGoalResponse created = new WorkoutGoalResponse(
                "goal-1", "user-1", GoalPeriod.WEEKLY, GoalMetric.SESSIONS, 4,
                ActivityType.RUNNING, true,
                LocalDateTime.of(2026, 6, 15, 8, 0),
                LocalDateTime.of(2026, 6, 15, 8, 0)
        );
        when(goalService.createGoal(eq("user-1"), any(WorkoutGoalRequest.class)))
                .thenReturn(ApiResponse.success("Workout goal created successfully", created));
        when(goalService.getGoals("user-1", false)).thenReturn(ApiResponse.success(List.of(created)));
        when(goalService.getGoals("user-empty", true)).thenReturn(ApiResponse.success(List.of()));
        when(goalService.updateGoal(eq("goal-1"), eq("user-1"), any(WorkoutGoalRequest.class)))
                .thenReturn(ApiResponse.success("Workout goal updated successfully", created));
        when(goalService.deleteGoal("goal-1", "user-1"))
                .thenReturn(ApiResponse.success("Workout goal deleted successfully", null));

        GoalProgressResponse progress = new GoalProgressResponse(
                "goal-1", GoalPeriod.WEEKLY, GoalMetric.SESSIONS, ActivityType.RUNNING,
                4, 2, 2, 50.0, false,
                LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 21), "UTC"
        );
        when(goalService.getCurrentProgress("user-1", "UTC")).thenReturn(ApiResponse.success(List.of(progress)));
        when(goalService.getCurrentProgress("user-empty", "Asia/Ho_Chi_Minh"))
                .thenReturn(ApiResponse.success(List.of()));

        mvc.perform(post("/api/goals")
                        .header("X-User-ID", " user-1 ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":4,\"activityType\":\"RUNNING\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("goal-1"))
                .andExpect(jsonPath("$.data.targetValue").value(4));

        mvc.perform(get("/api/goals").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value("goal-1"));

        mvc.perform(get("/api/goals")
                        .header("X-User-ID", "user-empty")
                        .param("activeOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        mvc.perform(get("/api/goals/current-progress").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].goalId").value("goal-1"))
                .andExpect(jsonPath("$.data[0].progressPercent").value(50.0));

        mvc.perform(get("/api/goals/current-progress")
                        .header("X-User-ID", "user-empty")
                        .param("timezone", "Asia/Ho_Chi_Minh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        mvc.perform(put("/api/goals/goal-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":4,\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Workout goal updated successfully"));

        mvc.perform(delete("/api/goals/goal-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Workout goal deleted successfully"));

        verify(goalService, never()).updateGoal(eq("current-progress"), any(), any());
        verify(goalService, never()).deleteGoal(eq("current-progress"), any());
    }

    @Test
    void achievementsEndpointReturnsExpectedSummary() throws Exception {
        AchievementsResponse achievements = new AchievementsResponse(
                1,
                10,
                List.of(new UnlockedBadgeResponse(
                        BadgeCode.FIRST_WORKOUT, "First Step", "Complete your first workout",
                        "SESSIONS", 1, LocalDateTime.of(2026, 6, 15, 8, 0), "act-1")),
                List.of(new BadgeMilestoneResponse(
                        BadgeCode.WORKOUTS_10, "Dedicated 10", "Complete 10 workouts",
                        "SESSIONS", 1, 10, 10.0))
        );
        when(achievementService.getAchievements("user-1", "UTC")).thenReturn(ApiResponse.success(achievements));

        mvc.perform(get("/api/achievements").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.unlockedCount").value(1))
                .andExpect(jsonPath("$.data.totalBadges").value(10))
                .andExpect(jsonPath("$.data.unlocked[0].code").value("FIRST_WORKOUT"))
                .andExpect(jsonPath("$.data.inProgress[0].code").value("WORKOUTS_10"))
                .andExpect(jsonPath("$.data.inProgress[0].progressPercent").value(10.0));

        verify(achievementService).getAchievements("user-1", "UTC");
    }

    @Test
    void endpointsValidateHeadersPayloadsTimezoneAndMap403And404Errors() throws Exception {
        // Blank and missing X-User-ID across all endpoints
        mvc.perform(post("/api/goals")
                        .header("X-User-ID", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/goals")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(get("/api/goals").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/goals/current-progress").header("X-User-ID", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(put("/api/goals/goal-1")
                        .header("X-User-ID", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(delete("/api/goals/goal-1").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/achievements")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(get("/api/achievements").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        // Bean Validation 400 on POST and PUT
        mvc.perform(post("/api/goals")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetValue\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors").isNotEmpty());

        mvc.perform(put("/api/goals/goal-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":1000001}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"));

        verifyNoInteractions(goalService, achievementService);

        // Invalid timezone -> 400
        when(goalService.getCurrentProgress("user-1", "Invalid/Zone"))
                .thenThrow(new IllegalArgumentException("Invalid timezone: Invalid/Zone"));
        when(achievementService.getAchievements("user-1", "Invalid/Zone"))
                .thenThrow(new IllegalArgumentException("Invalid timezone: Invalid/Zone"));

        mvc.perform(get("/api/goals/current-progress")
                        .header("X-User-ID", "user-1")
                        .param("timezone", "Invalid/Zone"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid timezone: Invalid/Zone"));

        mvc.perform(get("/api/achievements")
                        .header("X-User-ID", "user-1")
                        .param("timezone", "Invalid/Zone"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid timezone: Invalid/Zone"));

        // 403 & 404 from goalService
        when(goalService.updateGoal(eq("goal-1"), eq("user-2"), any(WorkoutGoalRequest.class)))
                .thenThrow(new GoalAccessDeniedException());
        when(goalService.deleteGoal("missing", "user-1"))
                .thenThrow(new GoalNotFoundException());

        mvc.perform(put("/api/goals/goal-1")
                        .header("X-User-ID", "user-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"WEEKLY\",\"metric\":\"SESSIONS\",\"targetValue\":3}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to workout goal"));

        mvc.perform(delete("/api/goals/missing").header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Workout goal not found"));
    }
}
