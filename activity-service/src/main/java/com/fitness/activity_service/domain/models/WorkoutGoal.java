package com.fitness.activity_service.domain.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "workout_goals")
@CompoundIndex(name = "idx_goal_user_active", def = "{'userId': 1, 'active': 1}")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WorkoutGoal {

    @Id
    private String id;

    private String userId;
    private GoalPeriod period;
    private GoalMetric metric;
    private Integer targetValue;
    private ActivityType activityType;

    @Builder.Default
    private boolean active = true;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
