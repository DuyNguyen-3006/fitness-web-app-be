package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.ActivityDeletedEvent;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.application.mapper.RecommendationMapper;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityMessageListener {

    private  final ActivityAiService aiService;
    private final RecommendationMapper recommendationMapper;
    private final RecommendationRepository recommendationRepository;

    @Value("${rabbitmq.queue.name}")
    private String queueName;

    @RabbitListener(queues = "${rabbitmq.queue.name}")
    public void processActivity(Activity activity) {
        log.info("Received activity message: {}", activity.getId());
        ApiResponse<GeneratedRecommendationResponse> result = aiService.generateRecommendation(activity);
        if (!result.success() || result.data() == null) {
            log.warn("Could not generate recommendation for activity {}: {}", activity.getId(), result.message());
            return;
        }
        Recommendation saved = recommendationRepository.save(recommendationMapper.toEntity(result.data()));
        log.info("Saved recommendation {} for activity {}", saved.getId(), activity.getId());
        log.info("Generated recommendation (totalTokenCount={}): {}",
                result.data().totalTokenCount(), result.data().recommendation());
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

}
