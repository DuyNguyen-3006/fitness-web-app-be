package com.fitness.activity_service.application.mapper;

import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.domain.models.Activity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Mapper(componentModel = "spring")
public interface ActivityMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Activity toEntity(ActivityRequest request);

    ActivityResponse toResponse(Activity activity);

    List<ActivityResponse> toResponses(List<Activity> activities);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "additionalMetrics", expression = "java(copyMetrics(request.getAdditionalMetrics()))")
    void updateEntityFromRequest(ActivityUpdateRequest request, @MappingTarget Activity activity);

    default Map<String, Object> copyMetrics(Map<String, Object> metrics) {
        return metrics == null ? null : new LinkedHashMap<>(metrics);
    }
}
