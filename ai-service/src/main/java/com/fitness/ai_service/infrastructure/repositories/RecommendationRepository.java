package com.fitness.ai_service.infrastructure.repositories;

import com.fitness.ai_service.domain.models.Recommendation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface RecommendationRepository extends MongoRepository<Recommendation, String> {
    List<Recommendation> findByUserIdOrderByCreatedAtDesc(String userId);

    Optional<Recommendation> findFirstByActivityIdOrderByCreatedAtDesc(String activityId);

    long deleteByActivityId(String activityId);
}
