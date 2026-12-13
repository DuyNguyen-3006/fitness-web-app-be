package com.fitness.activity_service.domain.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "user_achievements")
@CompoundIndex(name = "idx_achievement_user_badge", def = "{'userId': 1, 'badgeCode': 1}", unique = true)
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserAchievement {

    @Id
    private String id;

    private String userId;
    private BadgeCode badgeCode;
    private String triggerActivityId;
    private LocalDateTime unlockedAt;
}
