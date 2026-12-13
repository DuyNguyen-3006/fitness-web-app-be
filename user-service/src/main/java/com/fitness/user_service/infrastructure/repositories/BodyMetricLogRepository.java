package com.fitness.user_service.infrastructure.repositories;

import com.fitness.user_service.domain.models.BodyMetricLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface BodyMetricLogRepository extends JpaRepository<BodyMetricLog, String> {

    List<BodyMetricLog> findByUserIdOrderByRecordedDateDescCreatedAtDesc(String userId);

    List<BodyMetricLog> findByUserIdAndRecordedDateBetweenOrderByRecordedDateDescCreatedAtDesc(
            String userId,
            LocalDate from,
            LocalDate to
    );

    List<BodyMetricLog> findByUserIdAndRecordedDateGreaterThanEqualOrderByRecordedDateDescCreatedAtDesc(
            String userId,
            LocalDate from
    );

    List<BodyMetricLog> findByUserIdAndRecordedDateLessThanEqualOrderByRecordedDateDescCreatedAtDesc(
            String userId,
            LocalDate to
    );
}
