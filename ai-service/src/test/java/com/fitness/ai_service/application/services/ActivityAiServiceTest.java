package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.GeminiGenerationResult;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActivityAiServiceTest {

    @Test
    void mapsGeneratedContentIntoFullApiResponse() {
        GeminiService geminiService = mock(GeminiService.class);
        GeminiGenerationResult generated = new GeminiGenerationResult(
                """
                {"analysis":{"overall":"Keep a steady pace.","pace":"No distance recorded",\
                "heartRate":"No heart rate recorded","caloriesBurned":"Estimated calories"},\
                "improvements":[{"area":"Pacing","recommendation":"Start slowly"}],\
                "suggestions":[{"workout":"Easy run","description":"Run for 20 minutes"}],\
                "safety":["Stop if you feel dizzy"]}
                """, 929);
        when(geminiService.getGeminiResponse(anyString())).thenReturn(generated);

        Activity activity = new Activity();
        activity.setId("activity-1");
        activity.setUserId("user-1");
        activity.setType("RUNNING");
        activity.setDuration(30);

        ApiResponse<GeneratedRecommendationResponse> result =
                new ActivityAiService(geminiService).generateRecommendation(activity);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Recommendation generated successfully");
        assertThat(result.data().activityId()).isEqualTo("activity-1");
        assertThat(result.data().userId()).isEqualTo("user-1");
        assertThat(result.data().activityType()).isEqualTo("RUNNING");
        assertThat(result.data().recommendation()).contains("Overall: Keep a steady pace.",
                "Pace: No distance recorded", "Heart Rate: No heart rate recorded",
                "Calories Burned: Estimated calories");
        assertThat(result.data().improvements()).containsExactly("Area: Pacing, Recommendation: Start slowly");
        assertThat(result.data().suggestions()).containsExactly("Workout: Easy run, Description: Run for 20 minutes");
        assertThat(result.data().safety()).containsExactly("Stop if you feel dizzy");
        assertThat(result.data().createdAt()).isNotNull();
        assertThat(result.data().totalTokenCount()).isEqualTo(929);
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
        assertThat(result.data().createdAt()).isNotNull();
        assertThat(result.data().totalTokenCount()).isZero();
    }
}
