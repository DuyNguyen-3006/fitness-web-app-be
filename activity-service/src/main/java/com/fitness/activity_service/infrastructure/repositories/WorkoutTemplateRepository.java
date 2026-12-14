package com.fitness.activity_service.infrastructure.repositories;

import com.fitness.activity_service.domain.models.WorkoutTemplate;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface WorkoutTemplateRepository extends MongoRepository<WorkoutTemplate, String> {
    List<WorkoutTemplate> findBySystemTemplateTrueOrUserIdOrderBySystemTemplateDescCreatedAtDesc(String userId);

    List<WorkoutTemplate> findByUserIdOrderByCreatedAtDesc(String userId);

    List<WorkoutTemplate> findBySystemTemplateTrueOrderByNameAsc();

    boolean existsBySystemCode(String systemCode);
}
