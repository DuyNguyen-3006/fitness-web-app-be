package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.ActivityDeletedEvent;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.application.mapper.RecommendationMapper;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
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
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 6, 12, 0);
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-1"))
                .thenReturn(Optional.empty());
        RecommendationItem improvement = new RecommendationItem("Pacing", "Start slowly", RecommendationPriority.HIGH);
        RecommendationItem suggestion = new RecommendationItem("Easy run", "Run 20 minutes", RecommendationPriority.MEDIUM);
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of(improvement), List.of(suggestion), List.of("Warm up"),
                        createdAt, 929, RecommendationStatus.COMPLETED, null)));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-1");
            }
            return saved;
        });

        Activity activity = new Activity();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType("RUNNING");
        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate)
                .processActivity(activity);

        ArgumentCaptor<Recommendation> savedCaptor = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository, times(2)).save(savedCaptor.capture());

        Recommendation pending = savedCaptor.getAllValues().get(0);
        assertThat(pending.getStatus()).isEqualTo(RecommendationStatus.PENDING);
        assertThat(pending.getErrorMessage()).isNull();
        assertThat(pending.getTokenCount()).isNull();

        Recommendation completed = savedCaptor.getAllValues().get(1);
        assertThat(completed.getId()).isEqualTo("recommendation-1");
        assertThat(completed.getActivityId()).isEqualTo("activity-1");
        assertThat(completed.getUserId()).isEqualTo("user-1");
        assertThat(completed.getActivityType()).isEqualTo("RUNNING");
        assertThat(completed.getRecommendation()).isEqualTo("Keep a steady pace.");
        assertThat(completed.getImprovements()).containsExactly(improvement);
        assertThat(completed.getSuggestions()).containsExactly(suggestion);
        assertThat(completed.getSafety()).containsExactly("Warm up");
        assertThat(completed.getCreatedAt()).isEqualTo(createdAt);
        assertThat(completed.getStatus()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(completed.getErrorMessage()).isNull();
        assertThat(completed.getTokenCount()).isEqualTo(929);

        verify(rabbitTemplate).convertAndSend(
                eq("fitness-exchange"), eq("notification.events"), any(NotificationEvent.class));
        assertThat(output).contains("Saved recommendation recommendation-1", "totalTokenCount=929");
    }

    @Test
    void logsFailureAndPersistsFailedStatusWhenAiReturnsError(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-err"))
                .thenReturn(Optional.empty());
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-err");
            }
            return saved;
        });
        when(aiService.generateRecommendation(any(Activity.class)))
                .thenReturn(ApiResponse.error("Failed to process AI recommendation"));

        Activity activity = new Activity();
        activity.setId("activity-err");
        activity.setUserId("user-1");
        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate)
                .processActivity(activity);

        ArgumentCaptor<Recommendation> savedCaptor = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository, times(2)).save(savedCaptor.capture());
        assertThat(savedCaptor.getAllValues().get(0).getStatus()).isEqualTo(RecommendationStatus.PENDING);
        Recommendation failed = savedCaptor.getAllValues().get(1);
        assertThat(failed.getId()).isEqualTo("recommendation-err");
        assertThat(failed.getStatus()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(failed.getErrorMessage()).isEqualTo("Failed to process AI recommendation");

        verifyNoInteractions(rabbitTemplate);
        assertThat(output).contains("Could not generate recommendation", "Failed to process AI recommendation");
    }

    @Test
    void persistsFailedFallbackWithoutNotificationWhenGeminiReturnsMalformedJson() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 6, 12, 0);
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-bad-json"))
                .thenReturn(Optional.empty());
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-bad-json");
            }
            return saved;
        });
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success("Default recommendation generated due to processing error",
                        new GeneratedRecommendationResponse(
                                "activity-bad-json", "user-1", "RUNNING",
                                "No specific recommendations available.",
                                List.of(new RecommendationItem("Routine", "Continue with your current routine.", RecommendationPriority.LOW)),
                                List.of(new RecommendationItem("Guidance", "Consider consulting a fitness professional.", RecommendationPriority.LOW)),
                                List.of("Always warm up before exercising and stay hydrated."),
                                createdAt, 15, RecommendationStatus.FAILED, "Invalid JSON")));

        Activity activity = new Activity();
        activity.setId("activity-bad-json");
        activity.setUserId("user-1");
        activity.setType("RUNNING");

        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate)
                .processActivity(activity);

        ArgumentCaptor<Recommendation> savedCaptor = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository, times(2)).save(savedCaptor.capture());
        assertThat(savedCaptor.getAllValues().get(0).getStatus()).isEqualTo(RecommendationStatus.PENDING);
        Recommendation failed = savedCaptor.getAllValues().get(1);
        assertThat(failed.getId()).isEqualTo("recommendation-bad-json");
        assertThat(failed.getStatus()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(failed.getErrorMessage()).isEqualTo("Invalid JSON");
        assertThat(failed.getTokenCount()).isEqualTo(15);

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void persistsFailedStatusAndRethrowsWhenAiServiceThrows() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-ex"))
                .thenReturn(Optional.empty());
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-ex");
            }
            return saved;
        });
        when(aiService.generateRecommendation(any(Activity.class)))
                .thenThrow(new RuntimeException("Gemini timeout\nhttps://api.example.com?key=secret-key"));

        Activity activity = new Activity();
        activity.setId("activity-ex");
        activity.setUserId("user-1");
        ActivityMessageListener listener = new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate);

        assertThatThrownBy(() -> listener.processActivity(activity))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Gemini timeout");

        ArgumentCaptor<Recommendation> savedCaptor = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository, times(2)).save(savedCaptor.capture());
        assertThat(savedCaptor.getAllValues().get(0).getStatus()).isEqualTo(RecommendationStatus.PENDING);
        Recommendation failed = savedCaptor.getAllValues().get(1);
        assertThat(failed.getId()).isEqualTo("recommendation-ex");
        assertThat(failed.getStatus()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(failed.getErrorMessage())
                .contains("Gemini timeout")
                .doesNotContain("secret-key", "key=", "\n");
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void reusesExistingRecommendationIdOnRetry() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        LocalDateTime originalCreatedAt = LocalDateTime.of(2026, 10, 5, 8, 30);
        Recommendation existing = Recommendation.builder()
                .id("existing-rec-1")
                .activityId("activity-1")
                .userId("user-1")
                .status(RecommendationStatus.FAILED)
                .errorMessage("Previous failure")
                .createdAt(originalCreatedAt)
                .build();
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-1"))
                .thenReturn(Optional.of(existing));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Steady run.",
                        List.of(new RecommendationItem("Pacing", "Keep steady cadence", RecommendationPriority.MEDIUM)),
                        List.of(new RecommendationItem("Intervals", "4x400m repeats", RecommendationPriority.HIGH)),
                        List.of("Hydrate"),
                        LocalDateTime.of(2026, 10, 6, 12, 0), 929, RecommendationStatus.COMPLETED, null)));

        Activity activity = new Activity();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType("RUNNING");

        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate)
                .processActivity(activity);

        ArgumentCaptor<Recommendation> savedCaptor = ArgumentCaptor.forClass(Recommendation.class);
        verify(repository, times(2)).save(savedCaptor.capture());

        Recommendation pending = savedCaptor.getAllValues().get(0);
        assertThat(pending.getId()).isEqualTo("existing-rec-1");
        assertThat(pending.getStatus()).isEqualTo(RecommendationStatus.PENDING);
        assertThat(pending.getCreatedAt()).isEqualTo(originalCreatedAt);

        Recommendation completed = savedCaptor.getAllValues().get(1);
        assertThat(completed.getId()).isEqualTo("existing-rec-1");
        assertThat(completed.getStatus()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(completed.getCreatedAt()).isEqualTo(originalCreatedAt);
        assertThat(completed.getTokenCount()).isEqualTo(929);

        verify(rabbitTemplate).convertAndSend(
                eq("fitness-exchange"), eq("notification.events"), any(NotificationEvent.class));
    }

    @Test
    void ignoresNullActivityWithoutCallingAiOrRepository(CapturedOutput output) {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);

        new ActivityMessageListener(aiService, Mappers.getMapper(RecommendationMapper.class), repository, rabbitTemplate)
                .processActivity(null);

        verifyNoInteractions(aiService, repository, rabbitTemplate);
        assertThat(output).contains("Ignoring null activity message");
    }

    @Test
    void propagatesMongoSaveFailureSoRabbitCanRetry() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        when(repository.save(any(Recommendation.class))).thenThrow(new IllegalStateException("Mongo unavailable"));

        assertThatThrownBy(() -> new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivity(new Activity()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Mongo unavailable");
        verifyNoInteractions(aiService);
    }

    @Test
    void propagatesMongoSaveFailureOnFinalSaveAfterPendingSucceeds() {
        ActivityAiService aiService = mock(ActivityAiService.class);
        RecommendationRepository repository = mock(RecommendationRepository.class);
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of(), List.of(), List.of(), LocalDateTime.now(), 929,
                        RecommendationStatus.COMPLETED, null)));
        when(repository.save(any(Recommendation.class)))
                .thenAnswer(invocation -> {
                    Recommendation pending = invocation.getArgument(0);
                    pending.setId("rec-pending");
                    return pending;
                })
                .thenThrow(new IllegalStateException("Mongo write timeout"));

        assertThatThrownBy(() -> new ActivityMessageListener(
                aiService, Mappers.getMapper(RecommendationMapper.class), repository)
                .processActivity(new Activity()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Mongo write timeout");
        verify(repository, times(2)).save(any(Recommendation.class));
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
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-1"))
                .thenReturn(Optional.empty());
        when(aiService.generateRecommendation(any(Activity.class))).thenReturn(
                ApiResponse.success(new GeneratedRecommendationResponse(
                        "activity-1", "user-1", "RUNNING", "Keep a steady pace.",
                        List.of(new RecommendationItem("Pacing", "Start slowly", RecommendationPriority.HIGH)),
                        List.of(new RecommendationItem("Easy run", "Run 20 minutes", RecommendationPriority.MEDIUM)),
                        List.of("Warm up"),
                        LocalDateTime.of(2026, 10, 6, 12, 0), 500,
                        RecommendationStatus.COMPLETED, null)));
        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-1");
            }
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

        when(repository.save(any(Recommendation.class))).thenAnswer(invocation -> {
            Recommendation saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("recommendation-2");
            }
            return saved;
        });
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
                        List.of(), List.of(), List.of(), LocalDateTime.now(), 200,
                        RecommendationStatus.COMPLETED, null)));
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
        verify(repository, times(4)).save(any(Recommendation.class));
    }
}
