package com.fitness.activity_service.application.interfaces;

import com.fitness.activity_service.application.dto.achievement.AchievementsResponse;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.UserAchievement;
import com.fitness.common.api.ApiResponse;

import java.util.List;

public interface AchievementInterface {

    List<UserAchievement> evaluateAndAward(String userId, Activity triggerActivity);

    ApiResponse<AchievementsResponse> getAchievements(String userId, String timezone);
}
