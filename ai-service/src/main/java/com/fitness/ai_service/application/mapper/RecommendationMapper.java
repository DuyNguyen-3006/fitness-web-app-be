package com.fitness.ai_service.application.mapper;

import com.fitness.ai_service.application.dto.GeneratedRecommendationResponse;
import com.fitness.ai_service.domain.models.Recommendation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface RecommendationMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "tokenCount", source = "totalTokenCount")
    Recommendation toEntity(GeneratedRecommendationResponse response);
}
