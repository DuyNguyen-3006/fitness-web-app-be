package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.ActivityDeletedEvent;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.application.mapper.RecommendationMapper;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import com.fitness.common.api.ApiResponse;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
}
