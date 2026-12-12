package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.exceptions.ActivityAccessDeniedException;
import com.fitness.activity_service.application.exceptions.ActivityNotFoundException;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

class ActivityControllerTest {

    @Test
    void postActivityReturnsCreatedApiResponse() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityResponse activity = new ActivityResponse();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType(ActivityType.RUNNING);
        when(service.trackActivity(any())).thenReturn(ApiResponse.success("Activity tracked successfully", activity));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(post("/api/activities")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RUNNING\",\"duration\":30,\"caloriesBurned\":250}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("activity-1"));
        verify(service).trackActivity(any());
    }

    @Test
    void postActivityReturnsBadRequestForUnknownUser() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        when(service.trackActivity(any())).thenReturn(ApiResponse.error("Invalid user ID: missing"));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(post("/api/activities")
                        .header("X-User-ID", "missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RUNNING\",\"duration\":30,\"caloriesBurned\":250}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid user ID: missing"));
    }

    @Test
    void postActivityValidatesBodyAndUserHeader() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(post("/api/activities")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"duration\":0,\"caloriesBurned\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors").isNotEmpty());

        mvc.perform(post("/api/activities")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RUNNING\",\"duration\":30,\"caloriesBurned\":250}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(post("/api/activities")
                        .header("X-User-ID", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RUNNING\",\"duration\":30,\"caloriesBurned\":250}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(service);
    }

    @Test
    void getUserTrackReturnsUserActivitiesEnvelope() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityResponse activity = new ActivityResponse();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        when(service.getUserTrack("user-1")).thenReturn(ApiResponse.success(List.of(activity)));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value("activity-1"));
        verify(service).getUserTrack("user-1");
    }

    @Test
    void malformedActivityBodyUsesApiResponse() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(post("/api/activities")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid request body"));
    }

    @Test
    void getActivityByIdReturnsEnvelopeAndHandles403And404() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityResponse activity = new ActivityResponse();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        when(service.getActivityById("activity-1", "user-1"))
                .thenReturn(ApiResponse.success("Activity found", activity));
        when(service.getActivityById("activity-1", "user-2"))
                .thenThrow(new ActivityAccessDeniedException());
        when(service.getActivityById("missing", "user-1"))
                .thenThrow(new ActivityNotFoundException());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities/activity-1").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("activity-1"));
        mvc.perform(get("/api/activities/activity-1").header("X-User-ID", "user-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to activity"));
        mvc.perform(get("/api/activities/missing").header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Activity not found"));
        mvc.perform(get("/api/activities/activity-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void putActivityReturnsUpdatedApiResponseAndHandlesValidationAndErrors() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityResponse updated = new ActivityResponse();
        updated.setId("activity-1");
        updated.setUserId("user-1");
        updated.setType(ActivityType.CYCLING);
        updated.setDuration(45);
        updated.setCaloriesBurned(420);
        when(service.updateActivity(eq("activity-1"), eq("user-1"), any(ActivityUpdateRequest.class)))
                .thenReturn(ApiResponse.success("Activity updated successfully", updated));
        when(service.updateActivity(eq("activity-1"), eq("user-2"), any(ActivityUpdateRequest.class)))
                .thenThrow(new ActivityAccessDeniedException());
        when(service.updateActivity(eq("missing"), eq("user-1"), any(ActivityUpdateRequest.class)))
                .thenThrow(new ActivityNotFoundException());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(put("/api/activities/activity-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CYCLING\",\"duration\":45,\"caloriesBurned\":420}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Activity updated successfully"))
                .andExpect(jsonPath("$.data.id").value("activity-1"))
                .andExpect(jsonPath("$.data.type").value("CYCLING"))
                .andExpect(jsonPath("$.data.duration").value(45))
                .andExpect(jsonPath("$.data.caloriesBurned").value(420));
        verify(service).updateActivity(eq("activity-1"), eq("user-1"), any(ActivityUpdateRequest.class));

        mvc.perform(put("/api/activities/activity-1")
                        .header("X-User-ID", "user-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CYCLING\",\"duration\":45,\"caloriesBurned\":420}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to activity"));

        mvc.perform(put("/api/activities/missing")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CYCLING\",\"duration\":45,\"caloriesBurned\":420}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Activity not found"));
    }

    @Test
    void putActivityValidatesBodyAndUserHeader() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(put("/api/activities/activity-1")
                        .header("X-User-ID", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"duration\":0,\"caloriesBurned\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors").isNotEmpty());

        mvc.perform(put("/api/activities/activity-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CYCLING\",\"duration\":45,\"caloriesBurned\":420}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(put("/api/activities/activity-1")
                        .header("X-User-ID", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"CYCLING\",\"duration\":45,\"caloriesBurned\":420}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(service);
    }

    @Test
    void deleteActivityReturnsEnvelopeAndHandlesHeader403And404() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        when(service.deleteActivity("activity-1", "user-1"))
                .thenReturn(ApiResponse.success("Activity deleted successfully", null));
        when(service.deleteActivity("activity-1", "user-2"))
                .thenThrow(new ActivityAccessDeniedException());
        when(service.deleteActivity("missing", "user-1"))
                .thenThrow(new ActivityNotFoundException());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(delete("/api/activities/activity-1")
                        .header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Activity deleted successfully"));
        verify(service).deleteActivity("activity-1", "user-1");

        mvc.perform(delete("/api/activities/activity-1")
                        .header("X-User-ID", "user-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied to activity"));

        mvc.perform(delete("/api/activities/missing")
                        .header("X-User-ID", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Activity not found"));

        mvc.perform(delete("/api/activities/activity-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(delete("/api/activities/activity-1")
                        .header("X-User-ID", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }
}
