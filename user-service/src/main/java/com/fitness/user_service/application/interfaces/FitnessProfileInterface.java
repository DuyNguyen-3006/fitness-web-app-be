package com.fitness.user_service.application.interfaces;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogRequest;
import com.fitness.user_service.application.dto.fitness.BodyMetricLogResponse;
import com.fitness.user_service.application.dto.fitness.FitnessProfileRequest;
import com.fitness.user_service.application.dto.fitness.FitnessProfileResponse;

import java.time.LocalDate;
import java.util.List;

public interface FitnessProfileInterface {

    ApiResponse<FitnessProfileResponse> getMyFitnessProfile(String userIdentifier);

    ApiResponse<FitnessProfileResponse> upsertMyFitnessProfile(String userIdentifier, FitnessProfileRequest request);

    ApiResponse<FitnessProfileResponse> getFitnessProfileForInternal(String userIdentifier);

    ApiResponse<BodyMetricLogResponse> logBodyMetric(String userIdentifier, BodyMetricLogRequest request);

    ApiResponse<List<BodyMetricLogResponse>> getBodyMetrics(String userIdentifier, LocalDate from, LocalDate to);

    ApiResponse<Void> deleteBodyMetric(String userIdentifier, String logId);
}
