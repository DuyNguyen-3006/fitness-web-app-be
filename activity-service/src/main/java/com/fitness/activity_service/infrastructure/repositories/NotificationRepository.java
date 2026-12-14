package com.fitness.activity_service.infrastructure.repositories;

import com.fitness.activity_service.domain.models.Notification;
import com.fitness.activity_service.domain.models.NotificationType;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationRepository extends MongoRepository<Notification, String> {

    List<Notification> findByUserIdOrderByCreatedAtDesc(String userId);

    List<Notification> findByUserIdAndReadFalseOrderByCreatedAtDesc(String userId);

    long countByUserIdAndReadFalse(String userId);

    boolean existsByUserIdAndTypeAndReferenceId(String userId, NotificationType type, String referenceId);
}
