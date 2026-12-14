package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.template.StartTemplateLogRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateResponse;
import com.fitness.activity_service.application.exceptions.TemplateAccessDeniedException;
import com.fitness.activity_service.application.exceptions.TemplateNotFoundException;
import com.fitness.activity_service.application.interfaces.WorkoutTemplateInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkoutTemplateControllerTest {

    private WorkoutTemplateInterface templateService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        templateService = mock(WorkoutTemplateInterface.class);
        mvc = MockMvcBuilders
                .standaloneSetup(new WorkoutTemplateController(templateService))
                .setControllerAdvice(new ActivityExceptionHandler())
                .build();
    }

    @Test
    void crudAndQuickStartEndpointsReturnExpectedEnvelopes() throws Exception {
        WorkoutTemplateResponse systemTemplate = new WorkoutTemplateResponse(
                "sys-1", null, "SYS_5K_BEGINNER_RUN", true,
                "5K Beginner Run", "Steady 5K run", ActivityType.RUNNING, 35, 350,
                Map.of("distanceKm", 5.0),
                LocalDateTime.of(2026, 6, 15, 8, 0),
                LocalDateTime.of(2026, 6, 15, 8, 0)
        );
        WorkoutTemplateResponse personalTemplate = new WorkoutTemplateResponse(
                "tpl-1", "user-1", null, false,
                "Morning Tempo", "Threshold intervals", ActivityType.RUNNING, 40, 420,
                Map.of("paceTarget", "5:00/km"),
                LocalDateTime.of(2026, 6, 15, 9, 0),
                LocalDateTime.of(2026, 6, 15, 9, 0)
        );

        when(templateService.getTemplates("user-1", "all", null))
                .thenReturn(ApiResponse.success(List.of(systemTemplate, personalTemplate)));
        when(templateService.getTemplates("user-empty", "personal", "YOGA"))
                .thenReturn(ApiResponse.success(List.of()));
        when(templateService.getTemplateById("tpl-1", "user-1"))
                .thenReturn(ApiResponse.success(personalTemplate));
        when(templateService.createTemplate(eq("user-1"), any(WorkoutTemplateRequest.class)))
                .thenReturn(ApiResponse.success("Workout template created successfully", personalTemplate));
        when(templateService.updateTemplate(eq("tpl-1"), eq("user-1"), any(WorkoutTemplateRequest.class)))
                .thenReturn(ApiResponse.success("Workout template updated successfully", personalTemplate));
        when(templateService.deleteTemplate("tpl-1", "user-1"))
                .thenReturn(ApiResponse.success("Workout template deleted successfully", null));

        ActivityResponse quickLogDefault = new ActivityResponse();
        quickLogDefault.setId("act-1");
        quickLogDefault.setUserId("user-1");
        quickLogDefault.setType(ActivityType.RUNNING);
        quickLogDefault.setDuration(35);
        quickLogDefault.setCaloriesBurned(350);
        quickLogDefault.setAdditionalMetrics(Map.of("templateId", "sys-1", "templateName", "5K Beginner Run"));

        ActivityResponse quickLogOverride = new ActivityResponse();
        quickLogOverride.setId("act-2");
        quickLogOverride.setUserId("user-1");
        quickLogOverride.setType(ActivityType.RUNNING);
        quickLogOverride.setDuration(42);
        quickLogOverride.setCaloriesBurned(430);
        quickLogOverride.setAdditionalMetrics(Map.of("templateId", "sys-1", "templateName", "5K Beginner Run"));

        when(templateService.startLogFromTemplate(eq("sys-1"), eq("user-1"), isNull()))
                .thenReturn(ApiResponse.success("Activity tracked successfully", quickLogDefault));
        when(templateService.startLogFromTemplate(eq("sys-1"), eq("user-1"), any(StartTemplateLogRequest.class)))
                .thenReturn(ApiResponse.success("Activity tracked successfully", quickLogOverride));

        mvc.perform(get("/api/templates").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value("sys-1"))
                .andExpect(jsonPath("$.data[1].id").value("tpl-1"));

        mvc.perform(get("/api/templates")
                        .header("X-User-ID", "user-empty")
                        .param("scope", "personal")
                        .param("type", "YOGA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        mvc.perform(get("/api/templates/tpl-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("tpl-1"))
                .andExpect(jsonPath("$.data.name").value("Morning Tempo"));

        mvc.perform(post("/api/templates")
                        .header("X-User-ID", " user-1 ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Morning Tempo\",\"description\":\"Threshold intervals\",\"type\":\"RUNNING\",\"defaultDuration\":40,\"estimatedCalories\":420,\"defaultMetrics\":{\"paceTarget\":\"5:00/km\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Workout template created successfully"))
                .andExpect(jsonPath("$.data.id").value("tpl-1"));

        mvc.perform(put("/api/templates/tpl-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Morning Tempo\",\"type\":\"RUNNING\",\"defaultDuration\":40,\"estimatedCalories\":420}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Workout template updated successfully"));

        mvc.perform(delete("/api/templates/tpl-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Workout template deleted successfully"));

        // Quick-start with no body
        mvc.perform(post("/api/templates/sys-1/start-log").header("X-User-ID", " user-1 "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("act-1"))
                .andExpect(jsonPath("$.data.duration").value(35));

        // Quick-start with JSON override body
        mvc.perform(post("/api/templates/sys-1/start-log")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"duration\":42,\"caloriesBurned\":430,\"additionalMetrics\":{\"feeling\":\"strong\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("act-2"))
                .andExpect(jsonPath("$.data.duration").value(42));

        verify(templateService).startLogFromTemplate(eq("sys-1"), eq("user-1"), isNull());
        verify(templateService).startLogFromTemplate(eq("sys-1"), eq("user-1"), any(StartTemplateLogRequest.class));
    }

    @Test
    void validatesHeadersPayloadsQueryParamsAndMaps400403And404Errors() throws Exception {
        // Missing & blank X-User-ID across endpoints
        mvc.perform(get("/api/templates")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(get("/api/templates").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/templates/tpl-1").header("X-User-ID", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(post("/api/templates")
                        .header("X-User-ID", "  ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"type\":\"RUNNING\",\"defaultDuration\":30,\"estimatedCalories\":300}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(put("/api/templates/tpl-1")
                        .header("X-User-ID", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"type\":\"RUNNING\",\"defaultDuration\":30,\"estimatedCalories\":300}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(delete("/api/templates/tpl-1").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(post("/api/templates/tpl-1/start-log").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        // Bean Validation 400 on POST, PUT, and start-log override
        mvc.perform(post("/api/templates")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"defaultDuration\":0,\"estimatedCalories\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors").isNotEmpty());

        mvc.perform(put("/api/templates/tpl-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"type\":\"RUNNING\",\"defaultDuration\":1441,\"estimatedCalories\":20001}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"));

        mvc.perform(post("/api/templates/tpl-1/start-log")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"duration\":0,\"caloriesBurned\":-10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"));

        // Invalid JSON -> 400
        mvc.perform(post("/api/templates")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid request body"));

        verifyNoInteractions(templateService);

        // Invalid scope / type -> 400
        when(templateService.getTemplates("user-1", "invalid", null))
                .thenThrow(new IllegalArgumentException("Invalid scope 'invalid'. Allowed values: all, system, personal"));
        when(templateService.getTemplates("user-1", "all", "BAD_TYPE"))
                .thenThrow(new IllegalArgumentException("Invalid activity type: BAD_TYPE"));

        mvc.perform(get("/api/templates")
                        .header("X-User-ID", "user-1")
                        .param("scope", "invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid scope 'invalid'. Allowed values: all, system, personal"));

        mvc.perform(get("/api/templates")
                        .header("X-User-ID", "user-1")
                        .param("type", "BAD_TYPE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid activity type: BAD_TYPE"));

        // start-log returning ApiResponse.error(...) -> 400
        when(templateService.startLogFromTemplate(eq("sys-1"), eq("bad-user"), isNull()))
                .thenReturn(ApiResponse.error("Invalid user ID: bad-user"));

        mvc.perform(post("/api/templates/sys-1/start-log").header("X-User-ID", "bad-user"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid user ID: bad-user"));

        // 403 & 404 from templateService
        when(templateService.updateTemplate(eq("sys-1"), eq("user-1"), any(WorkoutTemplateRequest.class)))
                .thenThrow(new TemplateAccessDeniedException("System templates cannot be modified or deleted"));
        when(templateService.deleteTemplate("per-other", "user-1"))
                .thenThrow(new TemplateAccessDeniedException());
        when(templateService.getTemplateById("missing", "user-1"))
                .thenThrow(new TemplateNotFoundException());

        mvc.perform(put("/api/templates/sys-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"type\":\"RUNNING\",\"defaultDuration\":30,\"estimatedCalories\":300}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("System templates cannot be modified or deleted"));

        mvc.perform(delete("/api/templates/per-other").header("X-User-ID", "user-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to workout template"));

        mvc.perform(get("/api/templates/missing").header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Workout template not found"));
    }
}
