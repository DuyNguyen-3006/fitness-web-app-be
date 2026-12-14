package com.fitness.activity_service.domain.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.Map;

@Document(collection = "workout_templates")
@CompoundIndexes({
        @CompoundIndex(name = "idx_template_user_system", def = "{'userId': 1, 'systemTemplate': 1}"),
        @CompoundIndex(name = "idx_template_system_code", def = "{'systemCode': 1}", unique = true, sparse = true)
})
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WorkoutTemplate {

    @Id
    private String id;

    private String userId;
    private String systemCode;
    private boolean systemTemplate;
    private String name;
    private String description;
    private ActivityType type;
    private Integer defaultDuration;
    private Integer estimatedCalories;
    private Map<String, Object> defaultMetrics;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
