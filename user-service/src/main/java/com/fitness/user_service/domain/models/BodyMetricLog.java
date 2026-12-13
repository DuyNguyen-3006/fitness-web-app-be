package com.fitness.user_service.domain.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "body_metric_logs",
        indexes = @Index(name = "idx_body_metric_user_recorded", columnList = "user_id, recorded_date")
)
@Data
public class BodyMetricLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false)
    private Double weightKg;

    private Double bodyFatPercentage;

    private Double muscleMassKg;

    private Double waistCm;

    private Double chestCm;

    private Double hipCm;

    @Column(length = 500)
    private String note;

    @Column(nullable = false)
    private LocalDate recordedDate;

    private LocalDateTime createdAt;
}
