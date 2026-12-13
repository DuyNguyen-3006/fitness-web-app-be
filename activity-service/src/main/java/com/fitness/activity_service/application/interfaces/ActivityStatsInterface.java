package com.fitness.activity_service.application.interfaces;

import com.fitness.activity_service.application.dto.stats.ActivityStreakResponse;
import com.fitness.activity_service.application.dto.stats.ActivitySummaryResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTimeseriesResponse;
import com.fitness.activity_service.application.dto.stats.PersonalRecordResponse;
import com.fitness.common.api.ApiResponse;

import java.time.LocalDate;
import java.util.List;

public interface ActivityStatsInterface {

    ApiResponse<ActivitySummaryResponse> getSummary(String userId, String period, String timezone);

    ApiResponse<ActivityTimeseriesResponse> getTimeseries(
            String userId,
            String granularity,
            LocalDate from,
            LocalDate to,
            String timezone
    );

    ApiResponse<ActivityStreakResponse> getStreak(String userId, String timezone);

    ApiResponse<List<PersonalRecordResponse>> getPersonalRecords(String userId, String timezone);
}
