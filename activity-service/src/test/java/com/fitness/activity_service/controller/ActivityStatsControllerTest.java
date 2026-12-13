package com.fitness.activity_service.controller;

import com.fitness.activity_service.application.dto.stats.ActivityStreakResponse;
import com.fitness.activity_service.application.dto.stats.ActivitySummaryResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTimeseriesResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTypeBreakdown;
import com.fitness.activity_service.application.dto.stats.HeatmapDay;
import com.fitness.activity_service.application.dto.stats.PersonalRecordMetric;
import com.fitness.activity_service.application.dto.stats.PersonalRecordResponse;
import com.fitness.activity_service.application.dto.stats.TimeseriesPoint;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.application.interfaces.ActivityStatsInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivityStatsControllerTest {

    private ActivityInterface activityService;
    private ActivityStatsInterface statsService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        activityService = mock(ActivityInterface.class);
        statsService = mock(ActivityStatsInterface.class);
        mvc = MockMvcBuilders
                .standaloneSetup(new ActivityController(activityService), new ActivityStatsController(statsService))
                .setControllerAdvice(new ActivityExceptionHandler())
                .build();
    }

    @Test
    void allFourStatsEndpointsReturnOkApiResponseAndDoNotCollideWithGetById() throws Exception {
        ActivitySummaryResponse summary = new ActivitySummaryResponse(
                "30d", "UTC", LocalDate.of(2026, 5, 17), LocalDate.of(2026, 6, 15),
                2L, 75, 600, 37.5, 300.0, 2, ActivityType.RUNNING,
                Map.of(ActivityType.RUNNING, new ActivityTypeBreakdown(2L, 75, 600))
        );
        when(statsService.getSummary("user-1", "30d", "UTC")).thenReturn(ApiResponse.success(summary));

        ActivityTimeseriesResponse timeseries = new ActivityTimeseriesResponse(
                "daily", "UTC", LocalDate.of(2026, 6, 14), LocalDate.of(2026, 6, 15),
                List.of(new TimeseriesPoint("2026-06-15", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15), 1L, 30, 250))
        );
        when(statsService.getTimeseries("user-1", "daily", LocalDate.of(2026, 6, 14), LocalDate.of(2026, 6, 15), "UTC"))
                .thenReturn(ApiResponse.success(timeseries));

        ActivityStreakResponse streak = new ActivityStreakResponse(
                "UTC", 3, 5, 2, true, LocalDate.of(2026, 6, 15),
                List.of(new HeatmapDay(LocalDate.of(2026, 6, 15), 1, 30, 250, 2))
        );
        when(statsService.getStreak("user-1", "UTC")).thenReturn(ApiResponse.success(streak));

        PersonalRecordResponse pr = new PersonalRecordResponse(
                ActivityType.RUNNING, 2L,
                new PersonalRecordMetric<>("a1", 45, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 8, 0)),
                new PersonalRecordMetric<>("a1", 400, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 8, 0)),
                new PersonalRecordMetric<>("a1", 8.5, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 8, 0))
        );
        when(statsService.getPersonalRecords("user-1", "UTC")).thenReturn(ApiResponse.success(List.of(pr)));

        mvc.perform(get("/api/activities/stats/summary").header("X-User-ID", " user-1 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.period").value("30d"))
                .andExpect(jsonPath("$.data.totalActivities").value(2))
                .andExpect(jsonPath("$.data.favoriteType").value("RUNNING"));

        mvc.perform(get("/api/activities/stats/timeseries")
                        .header("X-User-ID", "user-1")
                        .param("from", "2026-06-14")
                        .param("to", "2026-06-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.granularity").value("daily"))
                .andExpect(jsonPath("$.data.points[0].label").value("2026-06-15"));

        mvc.perform(get("/api/activities/stats/streak").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.currentStreak").value(3))
                .andExpect(jsonPath("$.data.activeToday").value(true));

        mvc.perform(get("/api/activities/stats/personal-records").header("X-User-ID", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].type").value("RUNNING"))
                .andExpect(jsonPath("$.data[0].highestDistanceKm.value").value(8.5));

        verify(statsService).getSummary("user-1", "30d", "UTC");
        verify(statsService).getTimeseries("user-1", "daily", LocalDate.of(2026, 6, 14), LocalDate.of(2026, 6, 15), "UTC");
        verify(statsService).getStreak("user-1", "UTC");
        verify(statsService).getPersonalRecords("user-1", "UTC");
        verifyNoInteractions(activityService);
    }

    @Test
    void missingAndBlankUserIdHeaderReturnBadRequestOnAllFourEndpoints() throws Exception {
        for (String path : List.of(
                "/api/activities/stats/summary",
                "/api/activities/stats/timeseries",
                "/api/activities/stats/streak",
                "/api/activities/stats/personal-records"
        )) {
            mvc.perform(get(path))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Missing required header: X-User-ID"));

            mvc.perform(get(path).header("X-User-ID", "   "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("X-User-ID header is required"));
        }

        verifyNoInteractions(statsService);
    }

    @Test
    void invalidParametersAndServiceIllegalArgumentsReturnBadRequestApiResponse() throws Exception {
        when(statsService.getSummary("user-1", "bad", "UTC"))
                .thenThrow(new IllegalArgumentException("Invalid period. Allowed values: 7d, 30d, 90d, all"));
        when(statsService.getTimeseries(eq("user-1"), eq("bad"), isNull(), isNull(), eq("UTC")))
                .thenThrow(new IllegalArgumentException("Invalid granularity. Allowed values: daily, weekly"));
        when(statsService.getTimeseries(
                eq("user-1"), eq("daily"), eq(LocalDate.of(2026, 6, 15)), eq(LocalDate.of(2026, 6, 10)), eq("UTC")))
                .thenThrow(new IllegalArgumentException("from date must not be after to date"));
        when(statsService.getStreak("user-1", "Invalid/Zone"))
                .thenThrow(new IllegalArgumentException("Invalid timezone: Invalid/Zone"));

        mvc.perform(get("/api/activities/stats/summary")
                        .header("X-User-ID", "user-1")
                        .param("period", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid period. Allowed values: 7d, 30d, 90d, all"));

        mvc.perform(get("/api/activities/stats/timeseries")
                        .header("X-User-ID", "user-1")
                        .param("granularity", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid granularity. Allowed values: daily, weekly"));

        mvc.perform(get("/api/activities/stats/timeseries")
                        .header("X-User-ID", "user-1")
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid parameter 'from': not-a-date"));

        mvc.perform(get("/api/activities/stats/timeseries")
                        .header("X-User-ID", "user-1")
                        .param("from", "2026-06-15")
                        .param("to", "2026-06-10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("from date must not be after to date"));

        mvc.perform(get("/api/activities/stats/streak")
                        .header("X-User-ID", "user-1")
                        .param("timezone", "Invalid/Zone"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid timezone: Invalid/Zone"));

        mvc.perform(get("/api/activities/stats/timeseries")
                        .header("X-User-ID", "user-1")
                        .param("to", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid parameter 'to': not-a-date"));
    }

    @Test
    void personalRecordsEmptyListSerializesAsEmptyArray() throws Exception {
        when(statsService.getPersonalRecords("user-empty", "Asia/Ho_Chi_Minh"))
                .thenReturn(ApiResponse.success(List.of()));

        mvc.perform(get("/api/activities/stats/personal-records")
                        .header("X-User-ID", "user-empty")
                        .param("timezone", "Asia/Ho_Chi_Minh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
        verify(statsService).getPersonalRecords("user-empty", "Asia/Ho_Chi_Minh");
        verifyNoInteractions(activityService);
    }
}
