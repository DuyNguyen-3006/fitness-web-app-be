package com.fitness.activity_service.infrastructure.repositories;

import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ActivityRepository extends MongoRepository<Activity, String> {
    List<Activity> findByUserIdOrderByStartTimeDesc(String userId);

    List<Activity> findByUserIdAndTypeOrderByStartTimeDesc(String userId, ActivityType type);
}
