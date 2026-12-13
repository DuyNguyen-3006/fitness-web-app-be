package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.activity.ActivityFilterRequest;
import com.fitness.activity_service.application.dto.activity.ActivityPageResponse;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.exceptions.ActivityAccessDeniedException;
import com.fitness.activity_service.application.exceptions.ActivityNotFoundException;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
        ActivityPageResponse pageResponse = new ActivityPageResponse(
                List.of(activity), 0, 20, 1L, 1, false, false);
        when(service.getUserActivities(
                "user-1",
                new ActivityFilterRequest(null, null, null, null, null, null, null)))
                .thenReturn(ApiResponse.success(pageResponse));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].id").value("activity-1"))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.hasPrevious").value(false));
        verify(service).getUserActivities(
                "user-1",
                new ActivityFilterRequest(null, null, null, null, null, null, null));
    }

    @Test
    void getUserActivitiesForwardsFiltersAndHandlesInvalidRequests() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityFilterRequest expectedFilter = new ActivityFilterRequest(
                1, 10, "duration,asc", "RUNNING",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 15), "trail");
        ActivityPageResponse pageResponse = new ActivityPageResponse(
                List.of(), 1, 10, 0L, 0, false, true);
        when(service.getUserActivities("user-1", expectedFilter))
                .thenReturn(ApiResponse.success(pageResponse));
        when(service.getUserActivities(
                "user-1",
                new ActivityFilterRequest(null, null, "bad,asc", null, null, null, null)))
                .thenThrow(new IllegalArgumentException("Invalid sort field"));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", " user-1 ")
                        .param("page", "1")
                        .param("size", "10")
                        .param("sort", "duration,asc")
                        .param("type", "RUNNING")
                        .param("from", "2026-09-01")
                        .param("to", "2026-09-15")
                        .param("keyword", "trail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(10));
        verify(service).getUserActivities("user-1", expectedFilter);

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", "user-1")
                        .param("sort", "bad,asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid sort field"));

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", "user-1")
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(get("/api/activities"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(get("/api/activities").header("X-User-ID", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void exportActivitiesReturnsCsvAttachmentAndDoesNotCollideWithGetById() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        ActivityFilterRequest expectedFilter = new ActivityFilterRequest(
                null, null, "startTime,desc", "RUNNING",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), "park");
        String csvBody = "id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n"
                + "a1,user-1,RUNNING,30,250,2026-09-10T08:00,,,\n";
        when(service.exportActivitiesCsv("user-1", "csv", expectedFilter)).thenReturn(csvBody);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities/export")
                        .header("X-User-ID", " user-1 ")
                        .param("format", "csv")
                        .param("sort", "startTime,desc")
                        .param("type", "RUNNING")
                        .param("from", "2026-09-01")
                        .param("to", "2026-09-30")
                        .param("keyword", "park"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"activities.csv\""))
                .andExpect(content().string(csvBody));

        verify(service).exportActivitiesCsv("user-1", "csv", expectedFilter);
        verify(service, never()).getActivityById(eq("export"), any());
    }

    @Test
    void exportActivitiesReturnsJsonBadRequestForUnsupportedFormatOrInvalidHeader() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        when(service.exportActivitiesCsv(
                "user-1",
                "pdf",
                new ActivityFilterRequest(null, null, null, null, null, null, null)))
                .thenThrow(new IllegalArgumentException("Unsupported export format. Allowed values: csv"));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities/export")
                        .header("X-User-ID", "user-1")
                        .param("format", "pdf"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Unsupported export format. Allowed values: csv"));

        mvc.perform(get("/api/activities/export").param("format", "csv"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(get("/api/activities/export")
                        .header("X-User-ID", "   ")
                        .param("format", "csv"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("X-User-ID header is required"));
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

    @Test
    void exportDefaultsFormatToCsvAndRejectsInvalidQueryTypesWithJsonApiResponse() throws Exception {
        ActivityInterface service = mock(ActivityInterface.class);
        when(service.exportActivitiesCsv(eq("user-1"), eq("csv"), any(ActivityFilterRequest.class)))
                .thenReturn("id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ActivityController(service))
                .setControllerAdvice(new ActivityExceptionHandler()).build();

        mvc.perform(get("/api/activities/export")
                        .header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Disposition", "attachment; filename=\"activities.csv\""));
        verify(service).exportActivitiesCsv(eq("user-1"), eq("csv"), any(ActivityFilterRequest.class));

        mvc.perform(get("/api/activities/export")
                        .header("X-User-ID", "user-1")
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid parameter 'from': not-a-date"));

        mvc.perform(get("/api/activities")
                        .header("X-User-ID", "user-1")
                        .param("page", "not-an-int"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid parameter 'page': not-an-int"));
    }
}
