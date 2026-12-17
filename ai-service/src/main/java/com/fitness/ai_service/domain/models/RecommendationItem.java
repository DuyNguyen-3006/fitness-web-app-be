package com.fitness.ai_service.domain.models;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record RecommendationItem(
        String area,
        String detail,
        RecommendationPriority priority
) {
    private static final Pattern LEGACY_IMPROVEMENT_PATTERN =
            Pattern.compile("(?is)^Area:\\s*(.*?),\\s*Recommendation:\\s*(.*)$");
    private static final Pattern LEGACY_SUGGESTION_PATTERN =
            Pattern.compile("(?is)^Workout:\\s*(.*?),\\s*Description:\\s*(.*)$");

    public RecommendationItem {
        area = area == null ? "" : area.trim();
        detail = detail == null ? "" : detail.trim();
        priority = priority == null ? RecommendationPriority.MEDIUM : priority;
    }

    public static RecommendationItem fromLegacyString(String raw, String defaultArea) {
        String fallbackArea = (defaultArea == null || defaultArea.isBlank()) ? "General" : defaultArea.trim();
        if (raw == null || raw.isBlank()) {
            return new RecommendationItem(fallbackArea, "", RecommendationPriority.MEDIUM);
        }
        String trimmed = raw.trim();

        Matcher improvementMatcher = LEGACY_IMPROVEMENT_PATTERN.matcher(trimmed);
        if (improvementMatcher.matches()) {
            return fromMatchedGroups(improvementMatcher.group(1), improvementMatcher.group(2), fallbackArea, trimmed);
        }

        Matcher suggestionMatcher = LEGACY_SUGGESTION_PATTERN.matcher(trimmed);
        if (suggestionMatcher.matches()) {
            String suggestionFallback = fallbackArea.equals("General") ? "Workout" : fallbackArea;
            return fromMatchedGroups(suggestionMatcher.group(1), suggestionMatcher.group(2), suggestionFallback, trimmed);
        }

        return new RecommendationItem(fallbackArea, trimmed, RecommendationPriority.MEDIUM);
    }

    private static RecommendationItem fromMatchedGroups(
            String rawArea, String rawDetail, String fallbackArea, String rawOriginal) {
        String area = (rawArea == null || rawArea.isBlank()) ? fallbackArea : rawArea.trim();
        String detail = (rawDetail == null || rawDetail.isBlank()) ? rawOriginal : rawDetail.trim();
        return new RecommendationItem(area, detail, RecommendationPriority.MEDIUM);
    }
}
