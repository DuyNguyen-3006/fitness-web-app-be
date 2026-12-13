package com.fitness.activity_service.infrastructure.repositories;

import com.fitness.activity_service.domain.models.WorkoutGoal;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface WorkoutGoalRepository extends MongoRepository<WorkoutGoal, String> {
    List<WorkoutGoal> findByUserIdOrderByCreatedAtDesc(String userId);

    List<WorkoutGoal> findByUserIdAndActiveTrueOrderByCreatedAtDesc(String userId);
}
