package com.fitness.ai_service.controller;

import com.fitness.ai_service.application.dto.RecommendationResponse;
import com.fitness.ai_service.application.exceptions.RecommendationAccessDeniedException;
import com.fitness.ai_service.application.exceptions.RecommendationNotFoundException;
import com.fitness.ai_service.application.interfaces.RecommendationInterface;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecommendationControllerTest {
    @Test
    void userEndpointReturnsApiResponseEnvelopeAndRejectsBadHeadersOrForbidden() throws Exception {
        RecommendationInterface service = mock(RecommendationInterface.class);
        when(service.getUserRecommendation("user-1", "user-1"))
                .thenReturn(ApiResponse.success(List.<RecommendationResponse>of()));
        when(service.getUserRecommendation("user-1", "user-2"))
                .thenThrow(new RecommendationAccessDeniedException());
        var mvc = MockMvcBuilders.standaloneSetup(new RecommendationController(service))
                .setControllerAdvice(new RecommendationExceptionHandler()).build();

        mvc.perform(get("/api/recommendations/user/user-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        mvc.perform(get("/api/recommendations/user/user-1").header("X-User-ID", "user-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to recommendation"));

        mvc.perform(get("/api/recommendations/user/user-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(get("/api/recommendations/user/user-1").header("X-User-ID", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void activityEndpointReturnsApiResponseEnvelopeAndHandles403And404() throws Exception {
        RecommendationInterface service = mock(RecommendationInterface.class);
        RecommendationResponse response = new RecommendationResponse(
                "recommendation-1", "user-1", "activity-1", "RUNNING",
                "Keep a steady pace",
                List.of(new RecommendationItem("Pacing", "Start easy", RecommendationPriority.HIGH)),
                List.of(new RecommendationItem("Tempo Run", "15m moderate pace", RecommendationPriority.MEDIUM)),
                List.of("Hydrate well"), null,
                RecommendationStatus.COMPLETED, null, 929);
        when(service.getServiceRecommendation("activity-1", "user-1"))
                .thenReturn(ApiResponse.success(response));
        when(service.getServiceRecommendation("activity-1", "user-2"))
                .thenThrow(new RecommendationAccessDeniedException());
        when(service.getServiceRecommendation("missing", "user-1"))
                .thenThrow(new RecommendationNotFoundException("missing"));
        var mvc = MockMvcBuilders.standaloneSetup(new RecommendationController(service))
                .setControllerAdvice(new RecommendationExceptionHandler()).build();

        mvc.perform(get("/api/recommendations/activity/activity-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("recommendation-1"))
                .andExpect(jsonPath("$.data.improvements[0].area").value("Pacing"))
                .andExpect(jsonPath("$.data.improvements[0].detail").value("Start easy"))
                .andExpect(jsonPath("$.data.improvements[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.data.suggestions[0].area").value("Tempo Run"))
                .andExpect(jsonPath("$.data.suggestions[0].detail").value("15m moderate pace"))
                .andExpect(jsonPath("$.data.suggestions[0].priority").value("MEDIUM"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.errorMessage").value(nullValue()))
                .andExpect(jsonPath("$.data.tokenCount").value(929));

        mvc.perform(get("/api/recommendations/activity/activity-1").header("X-User-ID", "user-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(get("/api/recommendations/activity/missing").header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void activityEndpointRejectsBlankHeaderWithoutCallingService() throws Exception {
        RecommendationInterface service = mock(RecommendationInterface.class);
        var mvc = MockMvcBuilders.standaloneSetup(new RecommendationController(service))
                .setControllerAdvice(new RecommendationExceptionHandler()).build();

        mvc.perform(get("/api/recommendations/activity/activity-1").header("X-User-ID", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(service);
    }
}
