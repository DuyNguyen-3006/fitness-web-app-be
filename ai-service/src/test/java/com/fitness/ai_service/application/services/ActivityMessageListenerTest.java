package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.ActivityDeletedEvent;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.application.mapper.RecommendationMapper;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import com.fitness.common.api.ApiResponse;
import com.fitness.common.events.NotificationEvent;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@ExtendWith(OutputCaptureExtension.class)
class ActivityMessageListenerTest {

    @Test
    void savesMappedRecommendationAndLogsTokenUsage(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 6, 12, 0);
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of("Start slowly"), List.of("Easy run"), List.of("Warm up"), createdAt, 929)));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            saved.setId("recommendation-1");
            return saved;
        });

        Activity activity = new Activity();
        activity.setId("activity-1");
        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivity(activity);

        ArgumentCaptor<Recommendation> saved = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getActivityId()).isEqualTo("activity-1");
        assertThat(saved.getValue().getUserId()).isEqualTo("user-1");
        assertThat(saved.getValue().getActivityType()).isEqualTo("RUNNING");
        assertThat(saved.getValue().getRecommendation()).isEqualTo("Keep a steady pace.");
        assertThat(saved.getValue().getImprovements()).containsExactly("Start slowly");
        assertThat(saved.getValue().getSuggestions()).containsExactly("Easy run");
        assertThat(saved.getValue().getSafety()).containsExactly("Warm up");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(createdAt);
        assertThat(output).contains("Saved recommendation recommendation-1", "totalTokenCount=929");
    }

    @Test
    void logsFailureWithoutDereferencingMissingRecommendation(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        when(aiService.generateRecommendation(any(Activity.class)))
                .thenReturn(ApiResponse.error("Failed to process AI recommendation"));

        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivity(new Activity());

        assertThat(output).contains("Could not generate recommendation", "Failed to process AI recommendation");
        verifyNoInteractions(repository);
    }

    @Test
    void propagatesMongoSaveFailureSoRabbitCanRetry() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of(), List.of(), List.of(), LocalDateTime.now(), 929)));
        when(repository.save(any(Recommendation.class))).thenThrow(new IllegalStateException("Mongo unavailable"));

        assertThatThrownBy(() -> new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivity(new Activity()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Mongo unavailable");
    }

    @Test
    void deletesRecommendationsWhenValidActivityDeletedEventReceived(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        when(repository.deleteByActivityId("activity-1")).thenReturn(2L);

        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivityDeleted(new ActivityDeletedEvent("activity-1", "user-1"));

        verify(repository).deleteByActivityId("activity-1");
        assertThat(output).contains("Deleted 2 recommendation(s) for deleted activity activity-1");
    }

    @Test
    void ignoresNullOrBlankActivityDeletedEventWithoutCallingRepository(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        ActivityMessageListener listener = new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository);

        listener.processActivityDeleted(null);
        listener.processActivityDeleted(new ActivityDeletedEvent(null, "user-1"));
        listener.processActivityDeleted(new ActivityDeletedEvent("   ", "user-1"));

        verifyNoInteractions(repository);
        assertThat(output).contains("Ignoring activity deleted event with missing activityId");
    }

    @Test
    void processActivityPublishesNotificationEventAfterSavingRecommendation() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of("Start slowly"), List.of("Easy run"), List.of("Warm up"),
                        LocalDateTime.of(2026, 10, 6, 12, 0), 500)));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            saved.setId("recommendation-1");
            return saved;
        });

        Activity activity = new Activity();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType("RUNNING");

        ActivityMessageListener listener = new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate);
        listener.processActivity(activity);

        ArgumentCaptor<NotificationEvent> eventCaptor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq("fitness-exchange"), eq("notification.events"), eventCaptor.capture());

        NotificationEvent event = eventCaptor.getValue();
        assertThat(event.userId()).isEqualTo("user-1");
        assertThat(event.type()).isEqualTo("AI_RECOMMENDATION_READY");
        assertThat(event.title()).isEqualTo("AI Recommendation Ready");
        assertThat(event.message()).isEqualTo("Your AI workout recommendation for RUNNING is ready.");
        assertThat(event.referenceId()).isEqualTo("activity-1");
        assertThat(event.metadata())
                .containsEntry("activityId", "activity-1")
                .containsEntry("recommendationId", "recommendation-1")
                .containsEntry("activityType", "RUNNING");
    }

    @Test
    void processActivitySkipsNotificationOnAiFailureAndSwallowsBrokerExceptions() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        ActivityMessageListener listener = new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate);

        when(aiService.generateRecommendation(any(Activity.class)))
                .thenReturn(ApiResponse.error("AI error"));
        Activity failedActivity = new Activity();
        failedActivity.setId("activity-fail");
        failedActivity.setUserId("user-1");
        listener.processActivity(failedActivity);
        verifyNoInteractions(rabbitTemplate);

        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-2", "user-1", null, "Nice session.",
                        List.of(), List.of(), List.of(), LocalDateTime.now(), 200)));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            saved.setId("recommendation-2");
            return saved;
        });
        doThrow(new RuntimeException("RabbitMQ down"))
                .when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(NotificationEvent.class));

        Activity okActivity = new Activity();
        okActivity.setId("activity-2");
        okActivity.setUserId("user-1");
        listener.processActivity(okActivity);

        ArgumentCaptor<NotificationEvent> eventCaptor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq("fitness-exchange"), eq("notification.events"), eventCaptor.capture());
        assertThat(eventCaptor.getValue().message())
                .isEqualTo("Your AI workout recommendation for your workout is ready.");
        verify(repository).save(any(Recommendation.class));
    }
}
