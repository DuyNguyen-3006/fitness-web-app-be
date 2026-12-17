package com.fitness.ai_service.infrastructure.config;

import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import org.bson.Document;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;

import java.util.List;

@Configuration
@EnableMongoAuditing
public class MongoConfig {

    @Bean
    public MongoCustomConversions mongoCustomConversions() {
        return new MongoCustomConversions(List.of(
                new StringToRecommendationItemConverter(),
                new DocumentToRecommendationItemConverter()
        ));
    }

    @ReadingConverter
    static class StringToRecommendationItemConverter implements Converter<String, RecommendationItem> {
        @Override
        public RecommendationItem convert(String source) {
            return RecommendationItem.fromLegacyString(source, "General");
        }
    }

    @ReadingConverter
    static class DocumentToRecommendationItemConverter implements Converter<Document, RecommendationItem> {
        @Override
        public RecommendationItem convert(Document source) {
            if (source == null) {
                return null;
            }
            String area = firstNonBlank(source, "area", "workout", "category", "title");
            String detail = firstNonBlank(source, "detail", "recommendation", "description", "advice");
            if (area == null) {
                area = "General";
            }
            if (detail == null) {
                detail = "";
            }
            RecommendationPriority priority = RecommendationPriority.fromString(asString(source.get("priority")));
            return new RecommendationItem(area, detail, priority);
        }

        private static String firstNonBlank(Document source, String... keys) {
            for (String key : keys) {
                String value = asString(source.get(key));
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
            return null;
        }

        private static String asString(Object value) {
            return value == null ? null : value.toString();
        }
    }
}
