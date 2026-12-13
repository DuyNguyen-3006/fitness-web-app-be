package com.fitness.user_service.controller;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogRequest;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogResponse;
import com.fitness.user_service.application.dto.fitness.FitnessProfileRequest;
import com.fitness.user_service.application.dto.fitness.FitnessProfileResponse;
import com.fitness.user_service.application.dto.user.UserResponse;
import com.fitness.user_service.application.exceptions.BodyMetricAccessDeniedException;
import com.fitness.user_service.application.exceptions.BodyMetricLogNotFoundException;
import com.fitness.user_service.application.exceptions.FitnessProfileNotFoundException;
import com.fitness.user_service.application.exceptions.UserNotFoundException;
import com.fitness.user_service.application.interfaces.FitnessProfileInterface;
import com.fitness.user_service.application.interfaces.UserInterface;
import com.fitness.user_service.domain.models.FitnessLevel;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FitnessProfileControllerTest {

    private UserInterface userService;
    private FitnessProfileInterface fitnessProfileService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        userService = mock(UserInterface.class);
        fitnessProfileService = mock(FitnessProfileInterface.class);
        mvc = MockMvcBuilders
                .standaloneSetup(new UserController(userService), new FitnessProfileController(fitnessProfileService))
                .setControllerAdvice(new UserExceptionHandler())
                .build();
    }

    @Test
    void routesDoNotCollideWithUserControllerPaths() throws Exception {
        UserResponse userResponse = new UserResponse();
        userResponse.setId("user-123");
        when(userService.getUserProfile("user-123")).thenReturn(ApiResponse.success("User found", userResponse));
        when(fitnessProfileService.getMyFitnessProfile("kc-1")).thenReturn(ApiResponse.success(sampleProfileResponse()));
        when(fitnessProfileService.getFitnessProfileForInternal("user-123"))
                .thenReturn(ApiResponse.success(sampleProfileResponse()));

        mvc.perform(get("/api/users/user-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("user-123"));

        mvc.perform(get("/api/users/me/fitness-profile").header("X-User-ID", "kc-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bmiCategory").value("NORMAL"));

        mvc.perform(get("/api/users/internal/user-123/fitness-profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value("user-123"));
    }

    @Test
    void putFitnessProfileAndPostBodyMetricReturn200And201() throws Exception {
        when(fitnessProfileService.upsertMyFitnessProfile(eq("kc-1"), any(FitnessProfileRequest.class)))
                .thenReturn(ApiResponse.success("Fitness profile saved successfully", sampleProfileResponse()));
        when(fitnessProfileService.logBodyMetric(eq("kc-1"), any(BodyMetricLogRequest.class)))
                .thenReturn(ApiResponse.success("Body metric logged successfully", sampleLogResponse()));

        String profileBody = """
                {
                  "heightCm": 175.0,
                  "weightKg": 70.0,
                  "targetWeightKg": 68.0,
                  "dateOfBirth": "1996-06-15",
                  "gender": "MALE",
                  "fitnessLevel": "MODERATE",
                  "primaryGoal": "LOSE_WEIGHT",
                  "weeklyAvailabilityDays": 4
                }
                """;
        mvc.perform(put("/api/users/me/fitness-profile")
                        .header("X-User-ID", "kc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tdee").value(2555.56));

        String logBody = """
                {
                  "weightKg": 70.0,
                  "bodyFatPercentage": 16.5,
                  "note": "Morning weigh-in",
                  "recordedDate": "2026-06-15"
                }
                """;
        mvc.perform(post("/api/users/me/body-metrics")
                        .header("X-User-ID", "kc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("log-1"))
                .andExpect(jsonPath("$.data.bmi").value(22.86));
    }

    @Test
    void getBodyMetricsSupportsEmptyListAndDateFilters() throws Exception {
        when(fitnessProfileService.getBodyMetrics("kc-1", null, null))
                .thenReturn(ApiResponse.success(List.of()));
        when(fitnessProfileService.getBodyMetrics("kc-1", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15)))
                .thenReturn(ApiResponse.success(List.of(sampleLogResponse())));

        mvc.perform(get("/api/users/me/body-metrics").header("X-User-ID", "kc-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        mvc.perform(get("/api/users/me/body-metrics")
                        .header("X-User-ID", "kc-1")
                        .param("from", "2026-06-01")
                        .param("to", "2026-06-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("log-1"));
    }

    @Test
    void missingOrBlankHeaderAndValidationErrorsAndBadQueryParamsReturn400() throws Exception {
        mvc.perform(get("/api/users/me/fitness-profile"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Missing required header: X-User-ID"));

        mvc.perform(get("/api/users/me/fitness-profile").header("X-User-ID", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(put("/api/users/me/fitness-profile")
                        .header("X-User-ID", "  ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "heightCm": 175.0,
                                  "weightKg": 70.0,
                                  "dateOfBirth": "1996-06-15",
                                  "gender": "MALE",
                                  "fitnessLevel": "MODERATE",
                                  "primaryGoal": "MAINTAIN",
                                  "weeklyAvailabilityDays": 4
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/users/me/body-metrics")
                        .header("X-User-ID", "kc-1")
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid parameter: from"));

        mvc.perform(put("/api/users/me/fitness-profile")
                        .header("X-User-ID", "kc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "heightCm": 30.0,
                                  "weightKg": 10.0,
                                  "dateOfBirth": "2099-01-01",
                                  "gender": "MALE",
                                  "fitnessLevel": "MODERATE",
                                  "primaryGoal": "MAINTAIN",
                                  "weeklyAvailabilityDays": 8
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        mvc.perform(post("/api/users/me/body-metrics")
                        .header("X-User-ID", "kc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\": 5.0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        verifyNoInteractions(fitnessProfileService);
    }

    @Test
    void serviceExceptionsMapTo400_403_And_404() throws Exception {
        when(fitnessProfileService.getMyFitnessProfile("missing-user"))
                .thenThrow(new UserNotFoundException());
        when(fitnessProfileService.getFitnessProfileForInternal("no-profile"))
                .thenThrow(new FitnessProfileNotFoundException());
        when(fitnessProfileService.getBodyMetrics("kc-1", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 1)))
                .thenThrow(new IllegalArgumentException("from date must not be after to date"));
        when(fitnessProfileService.deleteBodyMetric("kc-1", "missing-log"))
                .thenThrow(new BodyMetricLogNotFoundException());
        when(fitnessProfileService.deleteBodyMetric("kc-1", "foreign-log"))
                .thenThrow(new BodyMetricAccessDeniedException());
        when(fitnessProfileService.deleteBodyMetric("kc-1", "owned-log"))
                .thenReturn(ApiResponse.success("Body metric log deleted successfully", null));

        mvc.perform(get("/api/users/me/fitness-profile").header("X-User-ID", "missing-user"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("User not found"));

        mvc.perform(get("/api/users/internal/no-profile/fitness-profile"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Fitness profile not found"));

        mvc.perform(get("/api/users/me/body-metrics")
                        .header("X-User-ID", "kc-1")
                        .param("from", "2026-06-15")
                        .param("to", "2026-06-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("from date must not be after to date"));

        mvc.perform(delete("/api/users/me/body-metrics/missing-log").header("X-User-ID", "kc-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Body metric log not found"));

        mvc.perform(delete("/api/users/me/body-metrics/foreign-log").header("X-User-ID", "kc-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied to body metric log"));

        mvc.perform(delete("/api/users/me/body-metrics/owned-log").header("X-User-ID", "kc-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void internalEndpointRejectsExternalUserHeaderAndAllEndpointsGuardHeadersAndEnums() throws Exception {
        mvc.perform(get("/api/users/internal/victim-1/fitness-profile")
                        .header("X-User-ID", "attacker-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Internal endpoint cannot be called via external user context"));

        mvc.perform(post("/api/users/me/body-metrics")
                        .header("X-User-ID", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\": 70.0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(get("/api/users/me/body-metrics").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(delete("/api/users/me/body-metrics/log-1").header("X-User-ID", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));

        mvc.perform(put("/api/users/me/fitness-profile")
                        .header("X-User-ID", "kc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"heightCm\":175,\"weightKg\":70,\"dateOfBirth\":\"1996-06-15\",\"gender\":\"UNKNOWN_ENUM\",\"fitnessLevel\":\"MODERATE\",\"primaryGoal\":\"MAINTAIN\",\"weeklyAvailabilityDays\":4}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request body"));

        verifyNoInteractions(fitnessProfileService, userService);
    }

    private static FitnessProfileResponse sampleProfileResponse() {
        return new FitnessProfileResponse(
                "fp-1",
                "user-123",
                175.0,
                70.0,
                68.0,
                LocalDate.of(1996, 6, 15),
                30,
                Gender.MALE,
                FitnessLevel.MODERATE,
                PrimaryGoal.LOSE_WEIGHT,
                4,
                22.86,
                "NORMAL",
                1648.75,
                2555.56,
                2055.56,
                LocalDateTime.of(2026, 6, 15, 10, 0),
                LocalDateTime.of(2026, 6, 15, 10, 0)
        );
    }

    private static BodyMetricLogResponse sampleLogResponse() {
        return new BodyMetricLogResponse(
                "log-1",
                "user-123",
                70.0,
                16.5,
                34.0,
                78.0,
                98.0,
                94.0,
                22.86,
                "Morning weigh-in",
                LocalDate.of(2026, 6, 15),
                LocalDateTime.of(2026, 6, 15, 10, 0)
        );
    }
}
