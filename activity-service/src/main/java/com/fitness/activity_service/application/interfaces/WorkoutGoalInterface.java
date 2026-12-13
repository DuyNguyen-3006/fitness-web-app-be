package com.fitness.activity_service.application.interfaces;

import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalRequest;
import com.fitness.activity_service.application.dto.goal.WorkoutGoalResponse;
import com.fitness.common.api.ApiResponse;

import java.util.List;

public interface WorkoutGoalInterface {

    ApiResponse<WorkoutGoalResponse> createGoal(String userId, WorkoutGoalRequest request);

    ApiResponse<List<WorkoutGoalResponse>> getGoals(String userId, boolean activeOnly);

    ApiResponse<WorkoutGoalResponse> updateGoal(String goalId, String userId, WorkoutGoalRequest request);

    ApiResponse<Void> deleteGoal(String goalId, String userId);

    ApiResponse<List<GoalProgressResponse>> getCurrentProgress(String userId, String timezone);
}
