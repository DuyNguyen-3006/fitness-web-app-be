package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.activity.ActivityDeletedEvent;
import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.exceptions.ActivityAccessDeniedException;
import com.fitness.activity_service.application.exceptions.ActivityNotFoundException;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.application.mapper.ActivityMapper;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityService implements ActivityInterface {
    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final UserValidationService userValidationService;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange.name}")
    private  String exchange;
    @Value("${rabbitmq.routing.key}")
    private String routingKey;
    @Value("${rabbitmq.deleted.routing.key:activity.deleted}")
    private String deletedRoutingKey;

    @Override
    public ApiResponse<ActivityResponse> trackActivity(ActivityRequest request) {

        ApiResponse<Boolean> validation = userValidationService.validateUser(request.getUserId());
        if (validation == null || !validation.success() || validation.data() == null) {
            throw new IllegalStateException("User validation failed");
        }
        if (!validation.data()) {
            return ApiResponse.error("Invalid user ID: " + request.getUserId());
        }

        Activity activity = activityMapper.toEntity(request);
        Activity saved = activityRepository.save(activity);

        //Publish the activity to RabbitMQ
        try {
            rabbitTemplate.convertAndSend(exchange, routingKey, activity);
        } catch (Exception e) {
            return ApiResponse.error("Failed to publish activity to RabbitMQ: " + e.getMessage());
        }


        return ApiResponse.success("Activity tracked successfully", activityMapper.toResponse(saved));
    }

    @Override
    public ApiResponse<List<ActivityResponse>> getUserTrack(String userId) {
        List<ActivityResponse> activities = activityMapper.toResponses(
                activityRepository.findByUserIdOrderByStartTimeDesc(userId));
        return ApiResponse.success(activities);
    }

    @Override
    public ApiResponse<ActivityResponse> getActivityById(String activityId, String userId) {
        Activity activity = activityRepository.findById(activityId)
                .orElseThrow(ActivityNotFoundException::new);
        if (userId == null || userId.isBlank() || !userId.equals(activity.getUserId())) {
            throw new ActivityAccessDeniedException();
        }
        return ApiResponse.success("Activity found", activityMapper.toResponse(activity));
    }

    @Override
    public ApiResponse<ActivityResponse> updateActivity(String activityId, String userId, ActivityUpdateRequest request) {
        Activity activity = activityRepository.findById(activityId)
                .orElseThrow(ActivityNotFoundException::new);
        if (userId == null || userId.isBlank() || !userId.equals(activity.getUserId())) {
            throw new ActivityAccessDeniedException();
        }
        activityMapper.updateEntityFromRequest(request, activity);
        activity.setUpdatedAt(LocalDateTime.now());
        Activity saved = activityRepository.save(activity);
        return ApiResponse.success("Activity updated successfully", activityMapper.toResponse(saved));
    }

    @Override
    public ApiResponse<Void> deleteActivity(String activityId, String userId) {
        Activity activity = activityRepository.findById(activityId)
                .orElseThrow(ActivityNotFoundException::new);
        if (userId == null || userId.isBlank() || !userId.equals(activity.getUserId())) {
            throw new ActivityAccessDeniedException();
        }
        activityRepository.delete(activity);
        try {
            rabbitTemplate.convertAndSend(
                    exchange,
                    deletedRoutingKey,
                    new ActivityDeletedEvent(activity.getId(), activity.getUserId()));
        } catch (Exception e) {
            log.warn("Failed to publish activity deleted event for {}: {}", activity.getId(), e.getMessage());
        }
        return ApiResponse.success("Activity deleted successfully", null);
    }
}
