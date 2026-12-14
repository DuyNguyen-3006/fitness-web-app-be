package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.activity.ActivityDeletedEvent;
import com.fitness.activity_service.application.dto.activity.ActivityFilterRequest;
import com.fitness.activity_service.application.dto.activity.ActivityPageResponse;
import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.activity.ActivityUpdateRequest;
import com.fitness.activity_service.application.dto.goal.GoalProgressResponse;
import com.fitness.activity_service.application.exceptions.ActivityAccessDeniedException;
import com.fitness.activity_service.application.exceptions.ActivityNotFoundException;
import com.fitness.activity_service.application.interfaces.AchievementInterface;
import com.fitness.activity_service.application.interfaces.WorkoutGoalInterface;
import com.fitness.activity_service.application.mapper.ActivityMapper;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.GoalMetric;
import com.fitness.activity_service.domain.models.GoalPeriod;
import com.fitness.activity_service.domain.models.UserAchievement;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import com.fitness.common.events.NotificationEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mapstruct.factory.Mappers;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    @Test
    void getUserActivitiesSupportsDefaultPaginationAndMultiPageSlicing() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));
        List<Activity> activities = List.of(
                Activity.builder().id("a5").userId("user-1").type(ActivityType.RUNNING).duration(50).caloriesBurned(500)
                        .startTime(LocalDateTime.of(2026, 9, 5, 8, 0)).build(),
                Activity.builder().id("a4").userId("user-1").type(ActivityType.CYCLING).duration(40).caloriesBurned(400)
                        .startTime(LocalDateTime.of(2026, 9, 4, 8, 0)).build(),
                Activity.builder().id("a3").userId("user-1").type(ActivityType.SWIMMING).duration(30).caloriesBurned(300)
                        .startTime(LocalDateTime.of(2026, 9, 3, 8, 0)).build(),
                Activity.builder().id("a2").userId("user-1").type(ActivityType.YOGA).duration(20).caloriesBurned(100)
                        .startTime(LocalDateTime.of(2026, 9, 2, 8, 0)).build(),
                Activity.builder().id("a1").userId("user-1").type(ActivityType.WALKING).duration(10).caloriesBurned(50)
                        .startTime(LocalDateTime.of(2026, 9, 1, 8, 0)).build()
        );
        when(repository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(activities);

        ApiResponse<ActivityPageResponse> defaultPage = service.getUserActivities(" user-1 ", null);
        assertTrue(defaultPage.success());
        assertEquals(0, defaultPage.data().page());
        assertEquals(20, defaultPage.data().size());
        assertEquals(5L, defaultPage.data().totalElements());
        assertEquals(1, defaultPage.data().totalPages());
        assertFalse(defaultPage.data().hasNext());
        assertFalse(defaultPage.data().hasPrevious());
        assertEquals(List.of("a5", "a4", "a3", "a2", "a1"),
                defaultPage.data().content().stream().map(ActivityResponse::getId).toList());

        ApiResponse<ActivityPageResponse> page0 = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 2, null, null, null, null, null));
        assertEquals(List.of("a5", "a4"), page0.data().content().stream().map(ActivityResponse::getId).toList());
        assertEquals(5L, page0.data().totalElements());
        assertEquals(3, page0.data().totalPages());
        assertTrue(page0.data().hasNext());
        assertFalse(page0.data().hasPrevious());

        ApiResponse<ActivityPageResponse> page1 = service.getUserActivities(
                "user-1", new ActivityFilterRequest(1, 2, null, null, null, null, null));
        assertEquals(List.of("a3", "a2"), page1.data().content().stream().map(ActivityResponse::getId).toList());
        assertTrue(page1.data().hasNext());
        assertTrue(page1.data().hasPrevious());

        ApiResponse<ActivityPageResponse> page2 = service.getUserActivities(
                "user-1", new ActivityFilterRequest(2, 2, null, null, null, null, null));
        assertEquals(List.of("a1"), page2.data().content().stream().map(ActivityResponse::getId).toList());
        assertFalse(page2.data().hasNext());
        assertTrue(page2.data().hasPrevious());

        ApiResponse<ActivityPageResponse> outOfRange = service.getUserActivities(
                "user-1", new ActivityFilterRequest(5, 2, null, null, null, null, null));
        assertTrue(outOfRange.data().content().isEmpty());
        assertEquals(5L, outOfRange.data().totalElements());
        assertFalse(outOfRange.data().hasNext());
        assertTrue(outOfRange.data().hasPrevious());
    }

    @Test
    void getUserActivitiesHandlesEmptyResultAndFiltersByTypeDateAndKeyword() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        when(repository.findByUserIdOrderByStartTimeDesc("empty-user")).thenReturn(List.of());
        ApiResponse<ActivityPageResponse> empty = service.getUserActivities(
                "empty-user", new ActivityFilterRequest(0, 20, null, null, null, null, null));
        assertTrue(empty.success());
        assertTrue(empty.data().content().isEmpty());
        assertEquals(0L, empty.data().totalElements());
        assertEquals(0, empty.data().totalPages());
        assertFalse(empty.data().hasNext());
        assertFalse(empty.data().hasPrevious());

        Map<String, Object> metricsWithNull = new HashMap<>();
        metricsWithNull.put("trailName", "Forest Loop");
        metricsWithNull.put("notes", null);

        Activity match = Activity.builder()
                .id("run-1").userId("user-1").type(ActivityType.RUNNING)
                .duration(45).caloriesBurned(420)
                .startTime(LocalDateTime.of(2026, 9, 10, 7, 0))
                .additionalMetrics(metricsWithNull)
                .build();
        Activity createdAtFallback = Activity.builder()
                .id("run-2").userId("user-1").type(ActivityType.RUNNING)
                .duration(30).caloriesBurned(280)
                .createdAt(LocalDateTime.of(2026, 9, 11, 7, 0))
                .additionalMetrics(Map.of("surface", "track"))
                .build();
        Activity outsideDate = Activity.builder()
                .id("run-3").userId("user-1").type(ActivityType.RUNNING)
                .duration(20).caloriesBurned(180)
                .startTime(LocalDateTime.of(2026, 9, 1, 7, 0))
                .additionalMetrics(Map.of("trailName", "Forest Loop"))
                .build();

        when(repository.findByUserIdAndTypeOrderByStartTimeDesc("user-1", ActivityType.RUNNING))
                .thenReturn(Arrays.asList(match, createdAtFallback, outsideDate, null));

        ApiResponse<ActivityPageResponse> byKeywordAndDate = service.getUserActivities(
                "user-1",
                new ActivityFilterRequest(
                        0, 10, "startTime,asc", "running",
                        LocalDate.of(2026, 9, 5), LocalDate.of(2026, 9, 12), "forest"));

        verify(repository).findByUserIdAndTypeOrderByStartTimeDesc("user-1", ActivityType.RUNNING);
        verify(repository, never()).findByUserIdOrderByStartTimeDesc("user-1");
        assertEquals(List.of("run-1"), byKeywordAndDate.data().content().stream().map(ActivityResponse::getId).toList());

        ApiResponse<ActivityPageResponse> byTypeKeyword = service.getUserActivities(
                "user-1",
                new ActivityFilterRequest(
                        0, 10, "startTime,asc", "RUNNING",
                        LocalDate.of(2026, 9, 5), LocalDate.of(2026, 9, 12), "RUN"));
        assertEquals(List.of("run-1", "run-2"),
                byTypeKeyword.data().content().stream().map(ActivityResponse::getId).toList());
    }

    @Test
    void getUserActivitiesSortsDeterministicallyAcrossAllowedFieldsWithNullsLast() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        Activity a1 = Activity.builder().id("a1").userId("user-1").type(ActivityType.YOGA)
                .duration(30).caloriesBurned(120).startTime(LocalDateTime.of(2026, 9, 1, 8, 0)).build();
        Activity a2 = Activity.builder().id("a2").userId("user-1").type(ActivityType.RUNNING)
                .duration(20).caloriesBurned(450).startTime(LocalDateTime.of(2026, 9, 2, 8, 0)).build();
        Activity a3 = Activity.builder().id("a3").userId("user-1").type(ActivityType.CYCLING)
                .duration(null).caloriesBurned(300).startTime(LocalDateTime.of(2026, 9, 3, 8, 0)).build();
        when(repository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(a3, a2, a1));

        ApiResponse<ActivityPageResponse> durationAsc = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "duration,asc", null, null, null, null));
        assertEquals(List.of("a2", "a1", "a3"),
                durationAsc.data().content().stream().map(ActivityResponse::getId).toList());

        ApiResponse<ActivityPageResponse> durationDesc = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "duration,desc", null, null, null, null));
        assertEquals(List.of("a1", "a2", "a3"),
                durationDesc.data().content().stream().map(ActivityResponse::getId).toList());

        ApiResponse<ActivityPageResponse> caloriesDesc = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "caloriesBurned,desc", null, null, null, null));
        assertEquals(List.of("a2", "a3", "a1"),
                caloriesDesc.data().content().stream().map(ActivityResponse::getId).toList());

        ApiResponse<ActivityPageResponse> startTimeAsc = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "startTime,asc", null, null, null, null));
        assertEquals(List.of("a1", "a2", "a3"),
                startTimeAsc.data().content().stream().map(ActivityResponse::getId).toList());
    }

    @Test
    void getUserActivitiesValidatesParametersBeforeQueryingRepository() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(" ", null));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(null, null));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(-1, 20, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 0, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 101, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 20, "unknown,asc", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 20, "startTime,sideways", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 20, "startTime,", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 20, "startTime,asc,extra", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 20, null, "SKYDIVING", null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.getUserActivities(
                "user-1", new ActivityFilterRequest(
                        0, 20, null, null, LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 5), null)));

        verifyNoInteractions(repository);
    }

    @Test
    void exportActivitiesCsvFormatsRowsEscapesRfc4180AndNeutralizesFormulaInjection() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        when(repository.findByUserIdOrderByStartTimeDesc("empty-user")).thenReturn(List.of());
        String emptyCsv = service.exportActivitiesCsv("empty-user", "csv", null);
        assertEquals("id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n",
                emptyCsv);

        Activity special = Activity.builder()
                .id("=SUM(A1,B1)")
                .userId("+user-1")
                .type(ActivityType.RUNNING)
                .duration(35)
                .caloriesBurned(320)
                .startTime(LocalDateTime.of(2026, 9, 10, 8, 30))
                .createdAt(LocalDateTime.of(2026, 9, 10, 9, 0))
                .updatedAt(LocalDateTime.of(2026, 9, 10, 9, 5))
                .additionalMetrics(Map.of(
                        "note", "Fast \"pace\", hill\nrun",
                        "distanceKm", 7.5))
                .build();
        Activity minusAndAt = Activity.builder()
                .id("-1+1")
                .userId("@eval")
                .type(ActivityType.YOGA)
                .duration(25)
                .caloriesBurned(90)
                .startTime(LocalDateTime.of(2026, 9, 9, 7, 0))
                .additionalMetrics(Map.of("=formula", "val"))
                .build();
        when(repository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(special, minusAndAt));

        String csv = service.exportActivitiesCsv(
                "user-1",
                "CSV",
                new ActivityFilterRequest(9, 1, "startTime,desc", null, null, null, null));

        String expected = "id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n"
                + "\"'=SUM(A1,B1)\",'+user-1,RUNNING,35,320,2026-09-10T08:30,2026-09-10T09:00,2026-09-10T09:05,"
                + "\"distanceKm=7.5; note=Fast \"\"pace\"\", hill\nrun\"\n"
                + "'-1+1,'@eval,YOGA,25,90,2026-09-09T07:00,,,'=formula=val\n";
        assertEquals(expected, csv);
    }

    @Test
    void exportActivitiesCsvRejectsUnsupportedFormatAndInvalidParamsBeforeRepository() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        assertThrows(IllegalArgumentException.class, () -> service.exportActivitiesCsv("user-1", "xml", null));
        assertThrows(IllegalArgumentException.class, () -> service.exportActivitiesCsv(" ", "csv", null));
        assertThrows(IllegalArgumentException.class, () -> service.exportActivitiesCsv(
                "user-1", "csv", new ActivityFilterRequest(null, null, "bad,asc", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.exportActivitiesCsv(
                "user-1", "csv", new ActivityFilterRequest(
                        null, null, null, null, LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 1), null)));

        verifyNoInteractions(repository);
    }

    @Test
    void activityDocumentDeclaresExpectedCompoundIndexes() {
        CompoundIndexes compoundIndexes = Activity.class.getAnnotation(CompoundIndexes.class);
        assertNotNull(compoundIndexes);
        CompoundIndex[] indexes = compoundIndexes.value();
        assertEquals(2, indexes.length);
        assertEquals("idx_user_start_time", indexes[0].name());
        assertEquals("{'userId': 1, 'startTime': -1}", indexes[0].def());
        assertEquals("idx_user_type_start_time", indexes[1].name());
        assertEquals("{'userId': 1, 'type': 1, 'startTime': -1}", indexes[1].def());
    }

    @Test
    void exportActivitiesCsvNeutralizesLeadingWhitespaceFormulasAndHandlesNullsAndFilters() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        when(repository.findByUserIdOrderByStartTimeDesc("null-user")).thenReturn(null);
        assertEquals("id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n",
                service.exportActivitiesCsv("null-user", null, null));

        java.util.Map<String, Object> metricsWithNullKey = new java.util.HashMap<>();
        metricsWithNullKey.put(null, "ignored");
        metricsWithNullKey.put("route", "  =CMD()\r\nline");
        Activity wsFormula = Activity.builder()
                .id(" =SUM(A1)")
                .userId("\n+1")
                .type(ActivityType.RUNNING)
                .duration(null)
                .caloriesBurned(null)
                .startTime(LocalDateTime.of(2026, 9, 10, 8, 0))
                .additionalMetrics(metricsWithNullKey)
                .build();
        Activity tabAndCr = Activity.builder()
                .id("\t-1")
                .userId("\r@eval")
                .type(ActivityType.RUNNING)
                .duration(20)
                .caloriesBurned(150)
                .startTime(LocalDateTime.of(2026, 9, 12, 8, 0))
                .build();
        when(repository.findByUserIdAndTypeOrderByStartTimeDesc("user-1", ActivityType.RUNNING))
                .thenReturn(List.of(wsFormula, tabAndCr));

        String csv = service.exportActivitiesCsv(
                "user-1",
                "csv",
                new ActivityFilterRequest(null, null, "startTime,asc", "RUNNING",
                        LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 12), "route"));
        assertTrue(csv.contains("' =SUM(A1)"));
        assertTrue(csv.contains("\"'\n+1\""));
        assertTrue(csv.contains("\"route=  =CMD()\r\nline\""));
        assertTrue(!csv.contains("\t-1")); // excluded by keyword "route"

        String allRunningCsv = service.exportActivitiesCsv(
                "user-1", "csv", new ActivityFilterRequest(null, null, "duration", "RUNNING", null, null, null));
        assertTrue(allRunningCsv.contains("'\t-1"));
        assertTrue(allRunningCsv.contains("\"'\r@eval\""));
    }

    @Test
    void paginationHandlesIntegerMaxValueWithoutOverflowAndDateKeywordSortEdgeCases() {
        ActivityRepository repository = mock(ActivityRepository.class);
        ActivityService service = createService(repository, mock(UserValidationService.class));

        Activity a1 = Activity.builder().id("b-id").userId("user-1").type(ActivityType.RUNNING)
                .duration(30).caloriesBurned(300)
                .startTime(LocalDateTime.of(2026, 9, 10, 8, 0))
                .createdAt(LocalDateTime.of(2026, 9, 10, 8, 5))
                .additionalMetrics(Map.of("terrain", "trail")).build();
        Activity a2 = Activity.builder().id("a-id").userId("user-1").type(ActivityType.CYCLING)
                .duration(30).caloriesBurned(300)
                .startTime(LocalDateTime.of(2026, 9, 10, 8, 0))
                .createdAt(LocalDateTime.of(2026, 9, 11, 8, 5)).build();
        Activity undated = Activity.builder().id("u-id").userId("user-1").type(null)
                .duration(15).caloriesBurned(100).startTime(null).createdAt(null).build();
        when(repository.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(a1, a2, undated));

        ApiResponse<ActivityPageResponse> maxPage = service.getUserActivities(
                "user-1", new ActivityFilterRequest(Integer.MAX_VALUE, 10, null, null, null, null, null));
        assertEquals(List.of(), maxPage.data().content());
        assertEquals(3L, maxPage.data().totalElements());
        assertEquals(1, maxPage.data().totalPages());
        assertEquals(false, maxPage.data().hasNext());
        assertEquals(true, maxPage.data().hasPrevious());

        // Tie-breaker on equal duration & startTime -> id ascending ("a-id" before "b-id"), undated excluded by from==to
        ApiResponse<ActivityPageResponse> sameDay = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "duration", null,
                        LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 10), null));
        assertEquals(List.of("a-id", "b-id"),
                sameDay.data().content().stream().map(ActivityResponse::getId).toList());

        // Keyword matching additionalMetrics key ("terrain")
        ApiResponse<ActivityPageResponse> keyMatch = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "createdAt,desc", null, null, null, "TERRAIN"));
        assertEquals(List.of("b-id"),
                keyMatch.data().content().stream().map(ActivityResponse::getId).toList());

        // Sort by type asc (nulls last)
        ApiResponse<ActivityPageResponse> byType = service.getUserActivities(
                "user-1", new ActivityFilterRequest(0, 10, "type,asc", null, null, null, null));
        assertEquals(List.of("a-id", "b-id", "u-id"),
                byType.data().content().stream().map(ActivityResponse::getId).toList());
    }

    @Test
    void trackActivityEvaluatesAchievementsAndDoesNotFailIfAchievementEvaluationThrows() {
        ActivityRepository repository = mock(ActivityRepository.class);
        UserValidationService validationService = mock(UserValidationService.class);
        AchievementInterface achievementService = mock(AchievementInterface.class);
        when(validationService.validateUser("user-1")).thenReturn(ApiResponse.success(true));

        ActivityService service = new ActivityService(
                repository,
                Mappers.getMapper(ActivityMapper.class),
                validationService,
                rabbitTemplate,
                achievementService
        );

        ActivityRequest request = new ActivityRequest();
        request.setUserId("user-1");
        request.setType(ActivityType.RUNNING);
        request.setDuration(30);
        request.setCaloriesBurned(250);
        request.setStartTime(LocalDateTime.of(2026, 9, 27, 9, 0));

        when(repository.save(any(Activity.class))).thenAnswer(invocation -> {
            Activity saved = invocation.getArgument(0);
            saved.setId("saved-1");
            return saved;
        });

        ApiResponse<ActivityResponse> normalResult = service.trackActivity(request);
        assertTrue(normalResult.success());
        verify(achievementService).evaluateAndAward(eq("user-1"), any(Activity.class));

        doThrow(new RuntimeException("Achievement DB error"))
                .when(achievementService)
                .evaluateAndAward(eq("user-1"), any(Activity.class));

        ApiResponse<ActivityResponse> resilientResult = service.trackActivity(request);
        assertTrue(resilientResult.success());
        assertEquals("Activity tracked successfully", resilientResult.message());
        assertEquals("saved-1", resilientResult.data().getId());
    }

    @Test
    void trackActivityPublishesBadgeAndGoalAchievedNotificationsResiliently() {
        ActivityRepository repository = mock(ActivityRepository.class);
        UserValidationService validationService = mock(UserValidationService.class);
        AchievementInterface achievementService = mock(AchievementInterface.class);
        WorkoutGoalInterface workoutGoalService = mock(WorkoutGoalInterface.class);
        NotificationEventPublisher notificationPublisher = mock(NotificationEventPublisher.class);
        when(validationService.validateUser("user-1")).thenReturn(ApiResponse.success(true));

        ActivityService service = new ActivityService(
                repository,
                Mappers.getMapper(ActivityMapper.class),
                validationService,
                rabbitTemplate,
                achievementService,
                workoutGoalService,
                notificationPublisher
        );

        ActivityRequest request = new ActivityRequest();
        request.setUserId("user-1");
        request.setType(ActivityType.RUNNING);
        request.setDuration(30);
        request.setCaloriesBurned(250);
        request.setStartTime(LocalDateTime.of(2026, 9, 27, 9, 0));

        when(repository.save(any(Activity.class))).thenAnswer(invocation -> {
            Activity saved = invocation.getArgument(0);
            saved.setId("saved-1");
            return saved;
        });

        when(achievementService.evaluateAndAward(eq("user-1"), any(Activity.class))).thenReturn(List.of(
                UserAchievement.builder()
                        .userId("user-1")
                        .badgeCode(BadgeCode.FIRST_WORKOUT)
                        .triggerActivityId("saved-1")
                        .build()
        ));

        LocalDate periodStart = LocalDate.of(2026, 9, 21);
        GoalProgressResponse achievedGoal = new GoalProgressResponse(
                "goal-1", GoalPeriod.WEEKLY, GoalMetric.SESSIONS, null,
                3, 3, 0, 100.0, true, periodStart, LocalDate.of(2026, 9, 27), "UTC");
        GoalProgressResponse pendingGoal = new GoalProgressResponse(
                "goal-2", GoalPeriod.MONTHLY, GoalMetric.CALORIES_BURNED, null,
                2000, 500, 1500, 25.0, false, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), "UTC");
        when(workoutGoalService.getCurrentProgress("user-1", "UTC"))
                .thenReturn(ApiResponse.success(List.of(achievedGoal, pendingGoal)));

        ApiResponse<ActivityResponse> result = service.trackActivity(request);
        assertTrue(result.success());

        ArgumentCaptor<NotificationEvent> eventCaptor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(notificationPublisher, times(2)).publish(eventCaptor.capture());

        List<NotificationEvent> published = eventCaptor.getAllValues();
        NotificationEvent badgeEvent = published.get(0);
        assertEquals("user-1", badgeEvent.userId());
        assertEquals("BADGE_UNLOCKED", badgeEvent.type());
        assertEquals("Badge Unlocked: First Step", badgeEvent.title());
        assertEquals("Complete your first workout", badgeEvent.message());
        assertEquals("FIRST_WORKOUT", badgeEvent.referenceId());
        assertEquals("FIRST_WORKOUT", badgeEvent.metadata().get("badgeCode"));
        assertEquals("SESSIONS", badgeEvent.metadata().get("category"));
        assertEquals("saved-1", badgeEvent.metadata().get("activityId"));

        NotificationEvent goalEvent = published.get(1);
        assertEquals("user-1", goalEvent.userId());
        assertEquals("GOAL_ACHIEVED", goalEvent.type());
        assertEquals("Workout Goal Achieved!", goalEvent.title());
        assertEquals("You achieved your weekly sessions goal (3/3).", goalEvent.message());
        assertEquals("goal-1:2026-09-21", goalEvent.referenceId());
        assertEquals("goal-1", goalEvent.metadata().get("goalId"));
        assertEquals("WEEKLY", goalEvent.metadata().get("period"));
        assertEquals("SESSIONS", goalEvent.metadata().get("metric"));
        assertEquals(3, goalEvent.metadata().get("targetValue"));
        assertEquals(3, goalEvent.metadata().get("currentValue"));
        assertEquals("2026-09-21", goalEvent.metadata().get("periodStart"));
        assertEquals("saved-1", goalEvent.metadata().get("activityId"));

        // Failure during goal evaluation or notification publishing must not break trackActivity
        when(workoutGoalService.getCurrentProgress("user-1", "UTC"))
                .thenThrow(new RuntimeException("Goal DB error"));
        doThrow(new RuntimeException("Notification publish failure"))
                .when(notificationPublisher).publish(any(NotificationEvent.class));

        ApiResponse<ActivityResponse> resilient = service.trackActivity(request);
        assertTrue(resilient.success());
        assertEquals("saved-1", resilient.data().getId());
    }
}
