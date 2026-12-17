package com.fitness.ai_service.application.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fitness.ai_service.application.dto.GeminiGenerationResult;
import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.domain.models.Activity;
import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityAiService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final GeminiService geminiService;

    public ApiResponse<GeneratedRecommendationResponse> generateRecommendation(Activity activity) {
        String prompt = createPromptForActivity(activity);
        GeminiGenerationResult response = geminiService.getGeminiResponse(prompt);
        log.info("Gemini response for activity {}: {}", activity.getId(), response == null ? "null" : response.text());
        return processAiResponse(activity, response);
    }

    private ApiResponse<GeneratedRecommendationResponse> processAiResponse(
            Activity activity, GeminiGenerationResult response) {
        try {
            String jsonContent = response == null || response.text() == null ? "" : response.text().strip();
            if (jsonContent.startsWith("```")) {
                jsonContent = jsonContent.replaceFirst("(?i)^```(?:json)?\\s*", "")
                        .replaceFirst("\\s*```$", "")
                        .strip();
            }
            JsonNode recommendation = OBJECT_MAPPER.readTree(jsonContent);
            if (recommendation == null || !recommendation.isObject()) {
                throw new IllegalArgumentException("Gemini recommendation must be a JSON object");
            }

            JsonNode analysisNode = recommendation.path("analysis");
            if (!analysisNode.isObject()) {
                throw new IllegalArgumentException("Gemini recommendation must contain an analysis object");
            }
            StringBuilder fullAnalysis = new StringBuilder();
            addAnalysisSection(fullAnalysis, analysisNode, "overall", "Overall: ");
            addAnalysisSection(fullAnalysis, analysisNode, "pace", "Pace: ");
            addAnalysisSection(fullAnalysis, analysisNode, "heartRate", "Heart Rate: ");
            addAnalysisSection(fullAnalysis, analysisNode, "caloriesBurned", "Calories Burned: ");

            if (fullAnalysis.isEmpty()) {
                throw new IllegalArgumentException("Gemini recommendation analysis must not be empty");
            }

            List<RecommendationItem> improvements = extractImprovements(recommendation.path("improvements"));
            List<RecommendationItem> suggestions = extractSuggestions(recommendation.path("suggestions"));
            List<String> safety = extractSafetyTips(recommendation.path("safety"));

            Recommendation result = Recommendation.builder()
                    .activityId(activity.getId())
                    .userId(activity.getUserId())
                    .activityType(activity.getType())
                    .recommendation(fullAnalysis.toString().trim())
                    .improvements(improvements)
                    .suggestions(suggestions)
                    .safety(safety)
                    .createdAt(LocalDateTime.now())
                    .build();

            return ApiResponse.success("Recommendation generated successfully",
                    new GeneratedRecommendationResponse(
                            result.getActivityId(), result.getUserId(), result.getActivityType(),
                            result.getRecommendation(), result.getImprovements(), result.getSuggestions(),
                            result.getSafety(), result.getCreatedAt(), response.totalTokenCount(),
                            RecommendationStatus.COMPLETED, null));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            log.warn("Failed to parse Gemini recommendation for activity {}: {}",
                    activity.getId(), e.getMessage());
            return createDefaultRecommendation(activity, response, e);
        }
    }

    private ApiResponse<GeneratedRecommendationResponse> createDefaultRecommendation(
            Activity activity, GeminiGenerationResult response, Exception error) {
        Recommendation defaultRecommendation = Recommendation.builder()
                .activityId(activity.getId())
                .userId(activity.getUserId())
                .activityType(activity.getType())
                .recommendation("No specific recommendations available.")
                .improvements(List.of(new RecommendationItem(
                        "Routine", "Continue with your current routine.", RecommendationPriority.LOW)))
                .suggestions(List.of(new RecommendationItem(
                        "Guidance", "Consider consulting a fitness professional.", RecommendationPriority.LOW)))
                .safety(Collections.singletonList("Always warm up before exercising and stay hydrated."))
                .createdAt(LocalDateTime.now())
                .build();

        Integer tokenCount = (response != null && response.totalTokenCount() != null)
                ? response.totalTokenCount()
                : 0;
        String errorMessage = sanitizeErrorMessage(
                error == null ? null : error.getMessage(),
                "Failed to parse AI recommendation response");

        return ApiResponse.success("Default recommendation generated due to processing error",
                new GeneratedRecommendationResponse(
                        defaultRecommendation.getActivityId(),
                        defaultRecommendation.getUserId(),
                        defaultRecommendation.getActivityType(),
                        defaultRecommendation.getRecommendation(),
                        defaultRecommendation.getImprovements(),
                        defaultRecommendation.getSuggestions(),
                        defaultRecommendation.getSafety(),
                        defaultRecommendation.getCreatedAt(),
                        tokenCount,
                        RecommendationStatus.FAILED,
                        errorMessage));
    }

    static String sanitizeErrorMessage(String rawMessage, String fallback) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return fallback;
        }
        String sanitized = rawMessage
                .replaceAll("(?i)([?&])key=[^&\\s]+&?", "$1")
                .replaceAll("[?&](?=\\s|$)", "")
                .replaceAll("(?i)\\bkey=[^&\\s]+", "")
                .replaceAll("[\\r\\n\\t]+", " ")
                .strip();
        if (sanitized.isBlank()) {
            return fallback;
        }
        return sanitized.length() > 500 ? sanitized.substring(0, 500) : sanitized;
    }

    private List<String> extractSafetyTips(JsonNode safetyNode) {
        List<String> safetyList = new ArrayList<>();
        if (safetyNode != null && safetyNode.isArray()) {
            safetyNode.forEach(item -> {
                String text = item.asText("").trim();
                if (!text.isEmpty()) {
                    safetyList.add(text);
                }
            });
        }
        return safetyList.isEmpty() ?
                Collections.singletonList("Follow general safety guidelines.") : safetyList;
    }

    private List<RecommendationItem> extractSuggestions(JsonNode suggestionsNode) {
        List<RecommendationItem> items = extractStructuredItems(
                suggestionsNode,
                new String[] {"area", "workout", "title", "name"},
                new String[] {"detail", "description", "recommendation", "advice"},
                "Next Workout");
        return items.isEmpty()
                ? List.of(new RecommendationItem(
                        "Next Workout", "No specific suggestions provided.", RecommendationPriority.LOW))
                : items;
    }

    private List<RecommendationItem> extractImprovements(JsonNode improvementsNode) {
        List<RecommendationItem> items = extractStructuredItems(
                improvementsNode,
                new String[] {"area", "category", "title", "topic"},
                new String[] {"detail", "recommendation", "description", "advice"},
                "General");
        return items.isEmpty()
                ? List.of(new RecommendationItem(
                        "General", "No specific improvements provided.", RecommendationPriority.LOW))
                : items;
    }

    private List<RecommendationItem> extractStructuredItems(
            JsonNode arrayNode, String[] areaKeys, String[] detailKeys, String defaultArea) {
        List<RecommendationItem> items = new ArrayList<>();
        if (arrayNode == null || !arrayNode.isArray()) {
            return items;
        }
        for (JsonNode itemNode : arrayNode) {
            if (itemNode == null || itemNode.isNull()) {
                continue;
            }
            if (itemNode.isObject()) {
                String area = firstNonBlankText(itemNode, areaKeys);
                String detail = firstNonBlankText(itemNode, detailKeys);
                if (area == null && detail == null) {
                    continue;
                }
                String resolvedArea = area != null ? area : defaultArea;
                String resolvedDetail = detail != null ? detail : resolvedArea;
                RecommendationPriority priority = RecommendationPriority.fromString(
                        firstNonBlankText(itemNode, "priority"));
                items.add(new RecommendationItem(resolvedArea, resolvedDetail, priority));
            } else if (itemNode.isTextual()) {
                String text = itemNode.asText("").trim();
                if (!text.isEmpty()) {
                    items.add(RecommendationItem.fromLegacyString(text, defaultArea));
                }
            }
        }
        return items;
    }

    private static String firstNonBlankText(JsonNode node, String... keys) {
        for (String key : keys) {
            JsonNode child = node.path(key);
            if (!child.isMissingNode() && !child.isNull()) {
                String value = child.asText("").trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return null;
    }

    private void addAnalysisSection(StringBuilder fullAnalysis, JsonNode analysisNode, String key, String prefix) {
        String value = analysisNode.path(key).asText("");
        if (!value.isBlank()) {
            fullAnalysis.append(prefix)
                    .append(value)
                    .append("\n\n");
        }
    }

    private String createPromptForActivity(Activity activity) {
        if (activity == null) {
            throw new IllegalArgumentException("Activity must not be null");
        }

        return String.format("""
                Analyze this fitness activity and provide detailed recommendations in the following JSON format:
                {
                  "analysis": {
                    "overall": "Overall analysis here",
                    "pace": "Pace analysis here",
                    "heartRate": "Heart rate analysis here",
                    "caloriesBurned": "Calories analysis here"
                  },
                  "improvements": [
                    {
                      "area": "Area name",
                      "detail": "Detailed improvement recommendation",
                      "priority": "HIGH"
                    }
                  ],
                  "suggestions": [
                    {
                      "area": "Workout name or focus area",
                      "detail": "Detailed next workout suggestion",
                      "priority": "MEDIUM"
                    }
                  ],
                  "safety": [
                    "Safety point 1",
                    "Safety point 2"
                  ]
                }

                Analyze this activity:
                Activity Type: %s
                Duration: %d minutes
                Calories Burned: %d
                Additional Metrics: %s

                Provide detailed analysis focusing on performance, improvements, next workouts, and safety.
                Use priority values HIGH, MEDIUM, or LOW for each improvement and suggestion.
                Ensure the response follows the EXACT JSON format shown above.
                """,
                activity.getType(),
                activity.getDuration(),
                activity.getCaloriesBurned(),
                activity.getAdditionalMetrics());
    }
}
