package com.fitness.ai_service.infrastructure.config;

import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import com.fitness.ai_service.domain.models.RecommendationStatus;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MongoConfigTest {

    private MappingMongoConverter converter;

    @BeforeEach
    void setUp() {
        MongoCustomConversions conversions = new MongoConfig().mongoCustomConversions();
        MongoMappingContext mappingContext = new MongoMappingContext();
        mappingContext.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        mappingContext.afterPropertiesSet();

        converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, mappingContext);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
    }

    @Test
    void writesAndReadsStructuredRecommendationItems() {
        Recommendation original = Recommendation.builder()
                .id("rec-1")
                .userId("user-1")
                .activityId("act-1")
                .activityType("RUNNING")
                .recommendation("Strong run")
                .improvements(List.of(
                        new RecommendationItem("Pacing", "Even negative splits", RecommendationPriority.HIGH),
                        new RecommendationItem("Cadence", "Shorten stride", RecommendationPriority.LOW)))
                .suggestions(List.of(
                        new RecommendationItem("Recovery Run", "20m easy jog", RecommendationPriority.MEDIUM)))
                .safety(List.of("Hydrate well"))
                .status(RecommendationStatus.COMPLETED)
                .tokenCount(420)
                .build();

        Document bson = new Document();
        converter.write(original, bson);

        Recommendation restored = converter.read(Recommendation.class, bson);
        assertThat(restored.getImprovements()).containsExactlyElementsOf(original.getImprovements());
        assertThat(restored.getSuggestions()).containsExactlyElementsOf(original.getSuggestions());
        assertThat(restored.getSafety()).containsExactly("Hydrate well");
    }

    @Test
    void readsLegacyWeekOneStringListsWithoutMappingErrors() {
        Document legacyDoc = new Document()
                .append("_id", "rec-legacy")
                .append("userId", "user-1")
                .append("activityId", "act-legacy")
                .append("activityType", "RUNNING")
                .append("recommendation", "Legacy analysis")
                .append("improvements", List.of(
                        "Area: Pacing, Recommendation: Start slowly, stay relaxed",
                        "Continue with your current routine."))
                .append("suggestions", List.of(
                        "Workout: Easy run, Description: Run for 20 minutes",
                        "Consider consulting a fitness professional."))
                .append("safety", List.of("Warm up"));

        Recommendation restored = converter.read(Recommendation.class, legacyDoc);

        assertThat(restored.getImprovements()).containsExactly(
                new RecommendationItem("Pacing", "Start slowly, stay relaxed", RecommendationPriority.MEDIUM),
                new RecommendationItem("General", "Continue with your current routine.", RecommendationPriority.MEDIUM));
        assertThat(restored.getSuggestions()).containsExactly(
                new RecommendationItem("Easy run", "Run for 20 minutes", RecommendationPriority.MEDIUM),
                new RecommendationItem("General", "Consider consulting a fitness professional.", RecommendationPriority.MEDIUM));
    }

    @Test
    void readsPartialOrLegacyObjectDocumentsWithDefensivePriorityFallback() {
        Document mixedDoc = new Document()
                .append("_id", "rec-mixed")
                .append("userId", "user-1")
                .append("activityId", "act-mixed")
                .append("improvements", List.of(
                        new Document("area", "Breathing").append("recommendation", "Breathe rhythmically").append("priority", "INVALID"),
                        new Document("detail", "Sleep 8 hours")))
                .append("suggestions", List.of(
                        new Document("workout", "Tempo Run").append("description", "15m threshold").append("priority", "high")));

        Recommendation restored = converter.read(Recommendation.class, mixedDoc);

        assertThat(restored.getImprovements()).containsExactly(
                new RecommendationItem("Breathing", "Breathe rhythmically", RecommendationPriority.MEDIUM),
                new RecommendationItem("General", "Sleep 8 hours", RecommendationPriority.MEDIUM));
        assertThat(restored.getSuggestions()).containsExactly(
                new RecommendationItem("Tempo Run", "15m threshold", RecommendationPriority.HIGH));
    }
}
