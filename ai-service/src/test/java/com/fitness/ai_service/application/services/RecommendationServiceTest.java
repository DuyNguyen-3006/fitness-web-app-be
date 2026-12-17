package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.exceptions.RecommendationAccessDeniedException;
import com.fitness.ai_service.application.exceptions.RecommendationNotFoundException;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.ai_service.infrastructure.repositories.RecommendationRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecommendationServiceTest {
    @Test
    void userRecommendationsAreMappedAndEmptyHistorySucceeds() {
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RecommendationService service = new RecommendationService(repository);
        RecommendationItem improvement = new RecommendationItem("Pacing", "Keep steady splits", RecommendationPriority.HIGH);
        RecommendationItem suggestion = new RecommendationItem("Recovery Run", "20m easy jog", RecommendationPriority.LOW);
        Recommendation recommendation = Recommendation.builder()
                .id("recommendation-1")
                .userId("user-1")
                .activityId("activity-1")
                .recommendation("Keep a steady pace")
                .improvements(List.of(improvement))
                .suggestions(List.of(suggestion))
                .status(RecommendationStatus.COMPLETED)
                .errorMessage(null)
                .tokenCount(420)
                .build();
        when(repository.findByUserIdOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(recommendation));
        when(repository.findByUserIdOrderByCreatedAtDesc("user-2"))
                .thenReturn(List.of());

        var found = service.getUserRecommendation("user-1", "user-1");
        assertThat(found.success()).isTrue();
        assertThat(found.data()).hasSize(1);
        assertThat(found.data().getFirst().activityId()).isEqualTo("activity-1");
        assertThat(found.data().getFirst().recommendation()).isEqualTo("Keep a steady pace");
        assertThat(found.data().getFirst().improvements()).containsExactly(improvement);
        assertThat(found.data().getFirst().suggestions()).containsExactly(suggestion);
        assertThat(found.data().getFirst().status()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(found.data().getFirst().errorMessage()).isNull();
        assertThat(found.data().getFirst().tokenCount()).isEqualTo(420);

        var empty = service.getUserRecommendation("user-2", "user-2");
        assertThat(empty.success()).isTrue();
        assertThat(empty.data()).isEmpty();
    }

    @Test
    void userRecommendationsRejectCrossUserAccess() {
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RecommendationService service = new RecommendationService(repository);

        assertThatThrownBy(() -> service.getUserRecommendation("user-1", "user-2"))
                .isInstanceOf(RecommendationAccessDeniedException.class);
        assertThatThrownBy(() -> service.getUserRecommendation("user-1", " "))
                .isInstanceOf(RecommendationAccessDeniedException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void activityRecommendationReturnsLatestOrRejectsForbiddenAndMissing() {
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RecommendationService service = new RecommendationService(repository);
        Recommendation recommendation = Recommendation.builder()
                .id("recommendation-2")
                .userId("user-1")
                .activityId("activity-1")
                .build();
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("activity-1"))
                .thenReturn(Optional.of(recommendation));
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("missing"))
                .thenReturn(Optional.empty());

        assertThat(service.getServiceRecommendation("activity-1", "user-1").data().id())
                .isEqualTo("recommendation-2");
        assertThatThrownBy(() -> service.getServiceRecommendation("activity-1", "user-2"))
                .isInstanceOf(RecommendationAccessDeniedException.class);
        assertThatThrownBy(() -> service.getServiceRecommendation("missing", "user-1"))
                .isInstanceOf(RecommendationNotFoundException.class);
    }

    @Test
    void legacyDocumentsWithoutStatusResolveDefensively() {
        RecommendationRepository repository = mock(RecommendationRepository.class);
        RecommendationService service = new RecommendationService(repository);

        Recommendation legacyCompleted = Recommendation.builder()
                .id("rec-legacy-ok")
                .userId("user-1")
                .activityId("act-1")
                .status(null)
                .errorMessage(null)
                .tokenCount(150)
                .build();
        Recommendation legacyFailed = Recommendation.builder()
                .id("rec-legacy-fail")
                .userId("user-1")
                .activityId("act-2")
                .status(null)
                .errorMessage("Gemini timeout")
                .tokenCount(0)
                .build();

        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("act-1"))
                .thenReturn(Optional.of(legacyCompleted));
        when(repository.findFirstByActivityIdOrderByCreatedAtDesc("act-2"))
                .thenReturn(Optional.of(legacyFailed));

        var okResponse = service.getServiceRecommendation("act-1", "user-1").data();
        assertThat(okResponse.status()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(okResponse.errorMessage()).isNull();
        assertThat(okResponse.tokenCount()).isEqualTo(150);

        var failedResponse = service.getServiceRecommendation("act-2", "user-1").data();
        assertThat(failedResponse.status()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(failedResponse.errorMessage()).isEqualTo("Gemini timeout");
        assertThat(failedResponse.tokenCount()).isZero();
    }
}
