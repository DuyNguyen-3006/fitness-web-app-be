package com.fitness.activity_service.infrastructure.repositories;

import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.UserAchievement;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface UserAchievementRepository extends MongoRepository<UserAchievement, String> {
    List<UserAchievement> findByUserIdOrderByUnlockedAtDesc(String userId);

    boolean existsByUserIdAndBadgeCode(String userId, BadgeCode badgeCode);
}
