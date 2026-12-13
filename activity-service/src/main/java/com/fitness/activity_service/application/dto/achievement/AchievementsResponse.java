package com.fitness.activity_service.application.dto.achievement;

import java.util.List;

public record AchievementsResponse(
        int unlockedCount,
        int totalBadges,
        List<UnlockedBadgeResponse> unlocked,
        List<BadgeMilestoneResponse> inProgress
) {
}
