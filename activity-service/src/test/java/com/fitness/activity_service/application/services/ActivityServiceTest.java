package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.activity.ActivityDeletedEvent;
import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.exceptions.ActivityAccessDeniedException;
import com.fitness.activity_service.application.exceptions.ActivityNotFoundException;
import com.fitness.activity_service.application.mapper.ActivityMapper;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mapstruct.factory.Mappers;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ActivityServiceTest {
    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);

    private ActivityService createService(ActivityRepository repository, UserValidationService validationService) {
        return new ActivityService(repository, Mappers.getMapper(ActivityMapper.class),
                validationService, rabbitTemplate);
    }

    @Test
    void trackActivitySavesRequestAndReturnsSavedData() {
        ActivityRepository repository = mock(ActivityRepository.class);
        UserValidationService validationService = mock(UserValidationService.class);
        when(validationService.validateUser("user-1")).thenReturn(ApiResponse.success(true));
        ActivityService service = createService(repository, validationService);
        ActivityRequest request = new ActivityRequest();
        request.setId("client-id");
        request.setUserId("user-1");
        request.setType(ActivityType.RUNNING);
        request.setDuration(30);
        request.setCaloriesBurned(250);
        request.setStartTime(LocalDateTime.of(2026, 9, 27, 9, 0));
        request.setAdditionalMetrics(Map.of("distanceKm", 5));

        when(repository.save(any(Activity.class))).thenAnswer(invocation -> {
            Activity activity = invocation.getArgument(0);
            assertNull(activity.getId());
            activity.setId("generated-id");
            activity.setCreatedAt(LocalDateTime.of(2026, 9, 27, 9, 1));
            return activity;
        });

        ApiResponse<ActivityResponse> result = service.trackActivity(request);
        ActivityResponse response = result.data();

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(repository).save(saved.capture());
        assertEquals(true, result.success());
        assertEquals("Activity tracked successfully", result.message());
        assertEquals("user-1", saved.getValue().getUserId());
        assertEquals("generated-id", response.getId());
        assertEquals(ActivityType.RUNNING, response.getType());
        assertEquals(30, response.getDuration());
        assertEquals(250, response.getCaloriesBurned());
        assertEquals(request.getAdditionalMetrics(), response.getAdditionalMetrics());
        assertEquals(LocalDateTime.of(2026, 9, 27, 9, 1), response.getCreatedAt());
    }

    @Test
    void trackActivityDoesNotSaveForUnknownUserOrFailedValidation() {
        ActivityRepository repository = mock(ActivityRepository.class);
        UserValidationService validationService = mock(UserValidationService.class);
        ActivityService service = createService(repository, validationService);
        ActivityRequest request = new ActivityRequest();
        request.setUserId("missing");

        when(validationService.validateUser("missing")).thenReturn(ApiResponse.success(false));
        ApiResponse<ActivityResponse> result = service.trackActivity(request);
        assertEquals(false, result.success());
        assertEquals("Invalid user ID: missing", result.message());
        verify(repository, never()).save(any(Activity.class));

        when(validationService.validateUser("missing")).thenReturn(ApiResponse.error("User service unavailable"));
        assertThrows(IllegalStateException.class, () -> service.trackActivity(request));
        verify(repository, never()).save(any(Activity.class));
    }

    @Test
    void getUserTrackReturnsActivitiesInRepositoryOrder() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        Activity newer = Activity.builder().id("newer").userId("user-1")
                .startTime(LocalDateTime.of(2026, 9, 28, 10, 0)).build();
        Activity older = Activity.builder().id("older").userId("user-1")
                .startTime(LocalDateTime.of(2026, 9, 27, 10, 0)).build();
        when(repository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(newer, older));

        ApiResponse<List<ActivityResponse>> result = service.getUserTrack("user-1");

        assertEquals(true, result.success());
        assertEquals(List.of("newer", "older"), result.data().stream().map(ActivityResponse::getId).toList());
        verify(repository).findByUserIdOrderByStartTimeDesc("user-1");
    }

    @Test
    void getActivityByIdMapsFoundActivityAndEnforcesOwnership() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        Activity activity = Activity.builder().id("activity-1").userId("user-1")
                .type(ActivityType.RUNNING).build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(activity));
        when(repository.findById("missing")).thenReturn(Optional.empty());

        ApiResponse<ActivityResponse> result = service.getActivityById("activity-1", "user-1");

        assertEquals(true, result.success());
        assertEquals("Activity found", result.message());
        assertEquals("activity-1", result.data().getId());
        assertEquals("user-1", result.data().getUserId());
        assertThrows(ActivityAccessDeniedException.class, () -> service.getActivityById("activity-1", "user-2"));
        assertThrows(ActivityNotFoundException.class, () -> service.getActivityById("missing", "user-1"));
    }

    @Test
    void updateActivityUpdatesMutableFieldsPreservingImmutableFields() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        LocalDateTime createdAt = LocalDateTime.of(2026, 9, 27, 8, 0);
        LocalDateTime initialUpdatedAt = LocalDateTime.of(2026, 9, 27, 8, 5);
        Activity existing = Activity.builder()
                .id("activity-1")
                .userId("user-1")
                .type(ActivityType.RUNNING)
                .duration(30)
                .caloriesBurned(250)
                .startTime(LocalDateTime.of(2026, 9, 27, 7, 30))
                .additionalMetrics(Map.of("distanceKm", 5))
                .createdAt(createdAt)
                .updatedAt(initialUpdatedAt)
                .build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(existing));
        when(repository.save(any(Activity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ActivityUpdateRequest request = new ActivityUpdateRequest();
        request.setType(ActivityType.CYCLING);
        request.setDuration(45);
        request.setCaloriesBurned(420);
        LocalDateTime newStartTime = LocalDateTime.of(2026, 9, 28, 9, 0);
        request.setStartTime(newStartTime);
        request.setAdditionalMetrics(Map.of("distanceKm", 15, "cadence", 85));

        ApiResponse<ActivityResponse> result = service.updateActivity("activity-1", "user-1", request);

        ArgumentCaptor<Activity> savedCaptor = ArgumentCaptor.forClass(Activity.class);
        verify(repository).save(savedCaptor.capture());
        Activity saved = savedCaptor.getValue();
        assertEquals("activity-1", saved.getId());
        assertEquals("user-1", saved.getUserId());
        assertEquals(createdAt, saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
        assertTrue(!saved.getUpdatedAt().isBefore(initialUpdatedAt));
        assertEquals(ActivityType.CYCLING, saved.getType());
        assertEquals(45, saved.getDuration());
        assertEquals(420, saved.getCaloriesBurned());
        assertEquals(newStartTime, saved.getStartTime());
        assertEquals(Map.of("distanceKm", 15, "cadence", 85), saved.getAdditionalMetrics());

        assertTrue(result.success());
        assertEquals("Activity updated successfully", result.message());
        assertEquals("activity-1", result.data().getId());
        assertEquals("user-1", result.data().getUserId());
        assertEquals(createdAt, result.data().getCreatedAt());
        assertEquals(ActivityType.CYCLING, result.data().getType());
        assertEquals(45, result.data().getDuration());
        assertEquals(420, result.data().getCaloriesBurned());
    }

    @Test
    void updateActivityEnforcesOwnershipAndNotFound() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        Activity existing = Activity.builder().id("activity-1").userId("user-1").build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(existing));
        when(repository.findById("missing")).thenReturn(Optional.empty());

        ActivityUpdateRequest request = new ActivityUpdateRequest();
        request.setType(ActivityType.WALKING);
        request.setDuration(20);
        request.setCaloriesBurned(100);

        assertThrows(ActivityAccessDeniedException.class,
                () -> service.updateActivity("activity-1", "user-2", request));
        assertThrows(ActivityNotFoundException.class,
                () -> service.updateActivity("missing", "user-1", request));
        verify(repository, never()).save(any(Activity.class));
    }

    @Test
    void deleteActivityDeletesAndPublishesDeletedEvent() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        ReflectionTestUtils.setField(service, "exchange", "fitness-exchange");
        ReflectionTestUtils.setField(service, "deletedRoutingKey", "activity.deleted");
        Activity existing = Activity.builder().id("activity-1").userId("user-1").build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(existing));

        ApiResponse<Void> result = service.deleteActivity("activity-1", "user-1");

        verify(repository).delete(existing);
        verify(rabbitTemplate).convertAndSend(
                "fitness-exchange",
                "activity.deleted",
                new ActivityDeletedEvent("activity-1", "user-1"));
        assertTrue(result.success());
        assertEquals("Activity deleted successfully", result.message());
        assertNull(result.data());
    }

    @Test
    void deleteActivityReturnsSuccessWhenBrokerPublishFails() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        ReflectionTestUtils.setField(service, "exchange", "fitness-exchange");
        ReflectionTestUtils.setField(service, "deletedRoutingKey", "activity.deleted");
        Activity existing = Activity.builder().id("activity-1").userId("user-1").build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(existing));
        doThrow(new RuntimeException("Broker unavailable"))
                .when(rabbitTemplate)
                .convertAndSend(
                        "fitness-exchange",
                        "activity.deleted",
                        new ActivityDeletedEvent("activity-1", "user-1"));

        ApiResponse<Void> result = service.deleteActivity("activity-1", "user-1");

        verify(repository).delete(existing);
        assertTrue(result.success());
        assertEquals("Activity deleted successfully", result.message());
        assertNull(result.data());
    }

    @Test
    void deleteActivityEnforcesOwnershipAndNotFound() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        Activity existing = Activity.builder().id("activity-1").userId("user-1").build();
        when(repository.findById("activity-1")).thenReturn(Optional.of(existing));
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(ActivityAccessDeniedException.class,
                () -> service.deleteActivity("activity-1", "user-2"));
        assertThrows(ActivityNotFoundException.class,
                () -> service.deleteActivity("missing", "user-1"));
        verify(repository, never()).delete(any(Activity.class));
        verifyNoInteractions(rabbitTemplate);
    }
}
