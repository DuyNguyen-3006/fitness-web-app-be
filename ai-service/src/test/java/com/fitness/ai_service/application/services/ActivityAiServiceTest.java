package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.GeminiGenerationResult;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ActivityAiServiceTest {

    @Test
    void mapsStructuredImprovementsAndSuggestionsIntoFullApiResponse() {
        GeminiService geminiService = mock(GeminiService.class);
        GeminiGenerationResult generated = new GeminiGenerationResult(
                """
                ```json
                {
                  "analysis": {
                    "overall": "Keep a steady pace.",
                    "pace": "No distance recorded",
                    "heartRate": "No heart rate recorded",
                    "caloriesBurned": "Estimated calories"
                  },
                  "improvements": [
                    {"area": "Pacing", "detail": "Start slowly for the first 5 minutes", "priority": "HIGH"},
                    {"area": "Cadence", "detail": "Aim for shorter strides", "priority": "low"}
                  ],
                  "suggestions": [
                    {"area": "Easy run", "detail": "Run for 20 minutes in zone 2", "priority": "MEDIUM"}
                  ],
                  "safety": ["Stop if you feel dizzy"]
                }
                ```
                """, 929);
        when(geminiService.getGeminiResponse(anyString())).thenReturn(generated);

        Activity activity = new Activity();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType("RUNNING");
        activity.setDuration(30);
        activity.setCaloriesBurned(320);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(geminiService).getGeminiResponse(promptCaptor.capture());
        assertThat(promptCaptor.getValue())
                .contains("\"area\"", "\"detail\"", "\"priority\"", "HIGH, MEDIUM, or LOW");

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Recommendation generated successfully");
        assertThat(result.data().activityId()).isEqualTo("activity-1");
        assertThat(result.data().userId()).isEqualTo("user-1");
        assertThat(result.data().activityType()).isEqualTo("RUNNING");
        assertThat(result.data().recommendation()).contains("Overall: Keep a steady pace.",
                "Pace: No distance recorded", "Heart Rate: No heart rate recorded",
                "Calories Burned: Estimated calories");
        assertThat(result.data().improvements()).containsExactly(
                new RecommendationItem("Pacing", "Start slowly for the first 5 minutes", RecommendationPriority.HIGH),
                new RecommendationItem("Cadence", "Aim for shorter strides", RecommendationPriority.LOW));
        assertThat(result.data().suggestions()).containsExactly(
                new RecommendationItem("Easy run", "Run for 20 minutes in zone 2", RecommendationPriority.MEDIUM));
        assertThat(result.data().safety()).containsExactly("Stop if you feel dizzy");
        assertThat(result.data().createdAt()).isNotNull();
        assertThat(result.data().totalTokenCount()).isEqualTo(929);
        assertThat(result.data().status()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(result.data().errorMessage()).isNull();
    }

    @Test
    void parsesLegacyFieldNamesPlainStringsAndNormalizesUnknownPriorities() {
        GeminiService geminiService = mock(GeminiService.class);
        GeminiGenerationResult generated = new GeminiGenerationResult(
                """
                {
                  "analysis": {"overall": "Solid endurance session."},
                  "improvements": [
                    {"area": "Pacing", "recommendation": "Start slowly", "priority": "URGENT"},
                    {"area": "", "detail": "Hydrate earlier"},
                    {},
                    "Area: Mobility, Recommendation: Stretch calves after running"
                  ],
                  "suggestions": [
                    {"workout": "Tempo run", "description": "15 minutes at threshold"},
                    "Focus on recovery walk tomorrow"
                  ],
                  "safety": ["  ", "Warm up properly"]
                }
                """, 410);
        when(geminiService.getGeminiResponse(anyString())).thenReturn(generated);

        Activity activity = new Activity();
        activity.setId("activity-legacy");
        activity.setUserId("user-1");
        activity.setType("RUNNING");
        activity.setDuration(40);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        assertThat(result.data().status()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(result.data().improvements()).containsExactly(
                new RecommendationItem("Pacing", "Start slowly", RecommendationPriority.MEDIUM),
                new RecommendationItem("General", "Hydrate earlier", RecommendationPriority.MEDIUM),
                new RecommendationItem("Mobility", "Stretch calves after running", RecommendationPriority.MEDIUM));
        assertThat(result.data().suggestions()).containsExactly(
                new RecommendationItem("Tempo run", "15 minutes at threshold", RecommendationPriority.MEDIUM),
                new RecommendationItem("Next Workout", "Focus on recovery walk tomorrow", RecommendationPriority.MEDIUM));
        assertThat(result.data().safety()).containsExactly("Warm up properly");
    }

    @Test
    void providesStructuredFallbacksWhenImprovementAndSuggestionArraysAreEmpty() {
        GeminiService geminiService = mock(GeminiService.class);
        when(geminiService.getGeminiResponse(anyString())).thenReturn(
                new GeminiGenerationResult("""
                        {"analysis":{"overall":"Good effort."},"improvements":[],"suggestions":[],"safety":[]}
                        """, 120));

        Activity activity = new Activity();
        activity.setId("activity-empty");
        activity.setUserId("user-1");
        activity.setType("YOGA");
        activity.setDuration(25);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        assertThat(result.data().status()).isEqualTo(RecommendationStatus.COMPLETED);
        assertThat(result.data().improvements()).containsExactly(
                new RecommendationItem("General", "No specific improvements provided.", RecommendationPriority.LOW));
        assertThat(result.data().suggestions()).containsExactly(
                new RecommendationItem("Next Workout", "No specific suggestions provided.", RecommendationPriority.LOW));
        assertThat(result.data().safety()).containsExactly("Follow general safety guidelines.");
    }

    @Test
    void returnsDefaultRecommendationWhenGeminiTextIsNotValidJson() {
        GeminiService geminiService = mock(GeminiService.class);
        when(geminiService.getGeminiResponse(anyString()))
                .thenReturn(new GeminiGenerationResult("not json", 15));

        Activity activity = new Activity();
        activity.setId("activity-2");
        activity.setType("RUNNING");
        activity.setDuration(30);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Default recommendation generated due to processing error");
        assertThat(result.data().activityId()).isEqualTo("activity-2");
        assertThat(result.data().recommendation()).isEqualTo("No specific recommendations available.");
        assertThat(result.data().improvements()).containsExactly(
                new RecommendationItem("Routine", "Continue with your current routine.", RecommendationPriority.LOW));
        assertThat(result.data().suggestions()).containsExactly(
                new RecommendationItem("Guidance", "Consider consulting a fitness professional.", RecommendationPriority.LOW));
        assertThat(result.data().createdAt()).isNotNull();
        assertThat(result.data().totalTokenCount()).isEqualTo(15);
        assertThat(result.data().status()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(result.data().errorMessage()).isNotBlank();
    }

    @Test
    void returnsFailedDefaultWithZeroTokensWhenGeminiResponseIsNull() {
        GeminiService geminiService = mock(GeminiService.class);
        when(geminiService.getGeminiResponse(anyString())).thenReturn(null);

        Activity activity = new Activity();
        activity.setId("activity-3");
        activity.setType("CYCLING");
        activity.setDuration(45);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Default recommendation generated due to processing error");
        assertThat(result.data().activityId()).isEqualTo("activity-3");
        assertThat(result.data().totalTokenCount()).isZero();
        assertThat(result.data().status()).isEqualTo(RecommendationStatus.FAILED);
        assertThat(result.data().errorMessage()).isNotBlank();
    }

    @Test
    void sanitizesErrorMessageByStrippingKeysNewlinesAndTruncating() {
        String longMessage = "Call failed\n\tfor https://api.example.com/v1?key=secret-123&alt=json "
                + "x".repeat(600);

        String sanitized = ActivityAiService.sanitizeErrorMessage(longMessage, "fallback");

        assertThat(sanitized)
                .doesNotContain("secret-123", "key=", "\n", "\t")
                .contains("https://api.example.com/v1?alt=json")
                .hasSize(500);
        assertThat(ActivityAiService.sanitizeErrorMessage("  \n\t ", "fallback"))
                .isEqualTo("fallback");
    }
}
