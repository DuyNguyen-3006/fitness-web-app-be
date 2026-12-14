package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.ActivityDeletedEvent;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.application.mapper.RecommendationMapper;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import com.fitness.common.api.ApiResponse;
import com.fitness.common.events.NotificationEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Slf4j
public class ActivityMessageListener {

    private final ActivityAiService aiService;
    private final RecommendationMapper recommendationMapper;
    private final RecommendationRepository recommendationRepository;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.queue.name}")
    private String queueName;
    @Value("${rabbitmq.exchange.name:fitness-exchange}")
    private String exchange = "fitness-exchange";
    @Value("${rabbitmq.notification.routing.key:notification.events}")
    private String notificationRoutingKey = "notification.events";

    @Autowired
    public ActivityMessageListener(
            ActivityAiService aiService,
            RecommendationMapper recommendationMapper,
            RecommendationRepository recommendationRepository,
            RabbitTemplate rabbitTemplate
    ) {
        this.aiService = aiService;
        this.recommendationMapper = recommendationMapper;
        this.recommendationRepository = recommendationRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    public ActivityMessageListener(
            ActivityAiService aiService,
            RecommendationMapper recommendationMapper,
            RecommendationRepository recommendationRepository
    ) {
        this(aiService, recommendationMapper, recommendationRepository, null);
    }

    @RabbitListener(queues = "${rabbitmq.queue.name}")
    public void processActivity(Activity activity) {
        if (activity == null) {
            log.warn("Ignoring null activity message");
            return;
        }
        log.info("Received activity message: {}", activity.getId());

        Recommendation existing = null;
        if (activity.getId() != null && !activity.getId().isBlank()) {
            existing = recommendationRepository
                    .findFirstByActivityIdOrderByCreatedAtDesc(activity.getId())
                    .orElse(null);
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdAt = (existing != null && existing.getCreatedAt() != null)
                ? existing.getCreatedAt()
                : now;
        Recommendation pendingRecord = Recommendation.builder()
                .id(existing != null ? existing.getId() : null)
                .activityId(activity.getId())
                .userId(activity.getUserId())
                .activityType(activity.getType())
                .status(RecommendationStatus.PENDING)
                .errorMessage(null)
                .tokenCount(null)
                .createdAt(createdAt)
                .updatedAt(now)
                .build();
        Recommendation savedPending = recommendationRepository.save(pendingRecord);
        Recommendation pending = savedPending != null ? savedPending : pendingRecord;

        ApiResponse<GeneratedRecommendationResponse> result;
        try {
            result = aiService.generateRecommendation(activity);
        } catch (RuntimeException ex) {
            Recommendation failedRecord = buildFailedRecommendation(
                    pending,
                    ActivityAiService.sanitizeErrorMessage(ex.getMessage(), ex.getClass().getSimpleName()));
            try {
                recommendationRepository.save(failedRecord);
            } catch (RuntimeException saveEx) {
                log.warn("Failed to persist FAILED recommendation for activity {}: {}",
                        activity.getId(), saveEx.getMessage());
            }
            throw ex;
        }

        if (result == null || !result.success() || result.data() == null) {
            String errorMessage = ActivityAiService.sanitizeErrorMessage(
                    result == null ? null : result.message(),
                    "Failed to generate AI recommendation");
            recommendationRepository.save(buildFailedRecommendation(pending, errorMessage));
            log.warn("Could not generate recommendation for activity {}: {}", activity.getId(), errorMessage);
            return;
        }

        Recommendation entity = recommendationMapper.toEntity(result.data());
        entity.setId(pending.getId());
        if (existing != null && existing.getCreatedAt() != null) {
            entity.setCreatedAt(existing.getCreatedAt());
        } else if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(pending.getCreatedAt());
        }
        entity.setUpdatedAt(LocalDateTime.now());
        if (entity.getStatus() == null) {
            entity.setStatus(RecommendationStatus.COMPLETED);
        }

        Recommendation saved = recommendationRepository.save(entity);
        Recommendation persisted = saved != null ? saved : entity;
        log.info("Saved recommendation {} for activity {} (status={}, totalTokenCount={})",
                persisted.getId(), activity.getId(), persisted.getStatus(), persisted.getTokenCount());

        if (persisted.getStatus() == RecommendationStatus.COMPLETED) {
            publishRecommendationReadyNotification(activity, persisted);
        }
    }

    private Recommendation buildFailedRecommendation(Recommendation pending, String errorMessage) {
        return Recommendation.builder()
                .id(pending.getId())
                .activityId(pending.getActivityId())
                .userId(pending.getUserId())
                .activityType(pending.getActivityType())
                .status(RecommendationStatus.FAILED)
                .errorMessage(errorMessage)
                .tokenCount(null)
                .createdAt(pending.getCreatedAt())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    @RabbitListener(queues = "${rabbitmq.deleted.queue.name:activity-deleted-queue}")
    public void processActivityDeleted(ActivityDeletedEvent event) {
        if (event == null || event.activityId() == null || event.activityId().isBlank()) {
            log.warn("Ignoring activity deleted event with missing activityId");
            return;
        }
        long deletedCount = recommendationRepository.deleteByActivityId(event.activityId());
        log.info("Deleted {} recommendation(s) for deleted activity {}", deletedCount, event.activityId());
    }

    private void publishRecommendationReadyNotification(Activity activity, Recommendation saved) {
        if (rabbitTemplate == null) {
            return;
        }
        String userId = saved.getUserId() != null && !saved.getUserId().isBlank()
                ? saved.getUserId()
                : activity.getUserId();
        if (userId == null || userId.isBlank()) {
            return;
        }

        String activityId = activity.getId() != null && !activity.getId().isBlank()
                ? activity.getId()
                : saved.getActivityId();
        String rawType = saved.getActivityType() != null && !saved.getActivityType().isBlank()
                ? saved.getActivityType()
                : activity.getType();
        String activityTypeLabel = (rawType == null || rawType.isBlank()) ? "your workout" : rawType.trim();

        Map<String, Object> metadata = new LinkedHashMap<>();
        if (activityId != null && !activityId.isBlank()) {
            metadata.put("activityId", activityId);
        }
        if (saved.getId() != null && !saved.getId().isBlank()) {
            metadata.put("recommendationId", saved.getId());
        }
        if (rawType != null && !rawType.isBlank()) {
            metadata.put("activityType", rawType.trim());
        }

        NotificationEvent event = new NotificationEvent(
                userId.trim(),
                "AI_RECOMMENDATION_READY",
                "AI Recommendation Ready",
                "Your AI workout recommendation for " + activityTypeLabel + " is ready.",
                activityId,
                metadata
        );

        try {
            rabbitTemplate.convertAndSend(exchange, notificationRoutingKey, event);
        } catch (Exception ex) {
            log.warn("Failed to publish AI recommendation notification for activity {}: {}",
                    activityId, ex.getMessage());
        }
    }

}
