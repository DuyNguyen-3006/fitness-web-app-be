package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.template.StartTemplateLogRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateResponse;
import com.fitness.activity_service.application.exceptions.TemplateAccessDeniedException;
import com.fitness.activity_service.application.exceptions.TemplateNotFoundException;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.WorkoutTemplate;
import com.fitness.activity_service.infrastructure.repositories.WorkoutTemplateRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkoutTemplateServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-06-15T10:30:00Z");

    private WorkoutTemplateService createService(
            WorkoutTemplateRepository repository,
            ActivityInterface activityService
    ) {
        return new WorkoutTemplateService(
                repository,
                activityService,
                Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
        );
    }

    private WorkoutTemplateRequest buildRequest(String name, ActivityType type, int duration, int calories) {
        WorkoutTemplateRequest request = new WorkoutTemplateRequest();
        request.setName(name);
        request.setDescription("  Custom workout template  ");
        request.setType(type);
        request.setDefaultDuration(duration);
        request.setEstimatedCalories(calories);
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("difficulty", "INTERMEDIATE");
        metrics.put("rounds", 4);
        request.setDefaultMetrics(metrics);
        return request;
    }

    @Test
    void createUpdateDeleteAndGetPersonalTemplates() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        ActivityInterface activityService = mock(ActivityInterface.class);
        WorkoutTemplateService service = createService(repository, activityService);

        WorkoutTemplateRequest createReq = buildRequest("  Tempo Run  ", ActivityType.RUNNING, 45, 480);

        when(repository.save(any(WorkoutTemplate.class))).thenAnswer(inv -> {
            WorkoutTemplate t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId("tpl-1");
            }
            return t;
        });

        ApiResponse<WorkoutTemplateResponse> created = service.createTemplate(" user-1 ", createReq);
        assertTrue(created.success());
        assertEquals("Workout template created successfully", created.message());
        assertEquals("tpl-1", created.data().id());
        assertEquals("user-1", created.data().userId());
        assertNull(created.data().systemCode());
        assertFalse(created.data().systemTemplate());
        assertEquals("Tempo Run", created.data().name());
        assertEquals("Custom workout template", created.data().description());
        assertEquals(ActivityType.RUNNING, created.data().type());
        assertEquals(45, created.data().defaultDuration());
        assertEquals(480, created.data().estimatedCalories());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 30), created.data().createdAt());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 30), created.data().updatedAt());

        // Mutating caller map does not affect stored template
        createReq.getDefaultMetrics().put("rounds", 99);
        assertEquals(4, created.data().defaultMetrics().get("rounds"));

        WorkoutTemplate stored = WorkoutTemplate.builder()
                .id("tpl-1")
                .userId("user-1")
                .systemTemplate(false)
                .name("Tempo Run")
                .description("Custom workout template")
                .type(ActivityType.RUNNING)
                .defaultDuration(45)
                .estimatedCalories(480)
                .defaultMetrics(Map.of("difficulty", "INTERMEDIATE"))
                .createdAt(LocalDateTime.of(2026, 6, 15, 10, 0))
                .updatedAt(LocalDateTime.of(2026, 6, 15, 10, 0))
                .build();

        when(repository.findById("tpl-1")).thenReturn(Optional.of(stored));

        ApiResponse<WorkoutTemplateResponse> fetched = service.getTemplateById(" tpl-1 ", " user-1 ");
        assertTrue(fetched.success());
        assertEquals("tpl-1", fetched.data().id());

        WorkoutTemplateRequest updateReq = buildRequest("Updated Tempo", ActivityType.CARDIO, 50, 520);
        updateReq.setDescription("   ");
        ApiResponse<WorkoutTemplateResponse> updated = service.updateTemplate("tpl-1", "user-1", updateReq);
        assertTrue(updated.success());
        assertEquals("Workout template updated successfully", updated.message());
        assertEquals("Updated Tempo", updated.data().name());
        assertNull(updated.data().description());
        assertEquals(ActivityType.CARDIO, updated.data().type());
        assertEquals(50, updated.data().defaultDuration());
        assertEquals(520, updated.data().estimatedCalories());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 0), updated.data().createdAt());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 30), updated.data().updatedAt());

        ApiResponse<Void> deleted = service.deleteTemplate("tpl-1", "user-1");
        assertTrue(deleted.success());
        assertEquals("Workout template deleted successfully", deleted.message());
        verify(repository).delete(stored);
    }

    @Test
    void getTemplatesSupportsScopesTypeFilterAndEmptyResults() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        ActivityInterface activityService = mock(ActivityInterface.class);
        WorkoutTemplateService service = createService(repository, activityService);

        WorkoutTemplate sysRun = WorkoutTemplate.builder()
                .id("sys-1").systemCode("SYS_5K_BEGINNER_RUN").systemTemplate(true)
                .name("5K Beginner Run").type(ActivityType.RUNNING).defaultDuration(35).estimatedCalories(350)
                .build();
        WorkoutTemplate sysYoga = WorkoutTemplate.builder()
                .id("sys-2").systemCode("SYS_MORNING_YOGA").systemTemplate(true)
                .name("Morning Yoga").type(ActivityType.YOGA).defaultDuration(25).estimatedCalories(110)
                .build();
        WorkoutTemplate personalHiit = WorkoutTemplate.builder()
                .id("per-1").userId("user-1").systemTemplate(false)
                .name("My HIIT").type(ActivityType.HIIT).defaultDuration(20).estimatedCalories(250)
                .build();

        when(repository.findBySystemTemplateTrueOrUserIdOrderBySystemTemplateDescCreatedAtDesc("user-1"))
                .thenReturn(List.of(sysRun, sysYoga, personalHiit));
        when(repository.findBySystemTemplateTrueOrderByNameAsc())
                .thenReturn(List.of(sysRun, sysYoga));
        when(repository.findByUserIdOrderByCreatedAtDesc("user-1"))
                .thenReturn(List.of(personalHiit));
        when(repository.findByUserIdOrderByCreatedAtDesc("empty-user"))
                .thenReturn(List.of());

        ApiResponse<List<WorkoutTemplateResponse>> all = service.getTemplates(" user-1 ", null, null);
        assertTrue(all.success());
        assertEquals(List.of("sys-1", "sys-2", "per-1"),
                all.data().stream().map(WorkoutTemplateResponse::id).toList());

        ApiResponse<List<WorkoutTemplateResponse>> systemOnly = service.getTemplates("user-1", "SYSTEM", "running");
        assertEquals(List.of("sys-1"), systemOnly.data().stream().map(WorkoutTemplateResponse::id).toList());

        ApiResponse<List<WorkoutTemplateResponse>> personalOnly = service.getTemplates("user-1", "personal", null);
        assertEquals(List.of("per-1"), personalOnly.data().stream().map(WorkoutTemplateResponse::id).toList());

        ApiResponse<List<WorkoutTemplateResponse>> empty = service.getTemplates("empty-user", "personal", null);
        assertTrue(empty.success());
        assertTrue(empty.data().isEmpty());
    }

    @Test
    void validatesInputsBeforeCallingRepository() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        ActivityInterface activityService = mock(ActivityInterface.class);
        WorkoutTemplateService service = createService(repository, activityService);

        assertThrows(IllegalArgumentException.class, () -> service.getTemplates(" ", "all", null));
        assertThrows(IllegalArgumentException.class, () -> service.getTemplates("user-1", "invalid", null));
        assertThrows(IllegalArgumentException.class, () -> service.getTemplates("user-1", "all", "UNKNOWN_TYPE"));
        assertThrows(IllegalArgumentException.class, () -> service.getTemplateById(" ", "user-1"));
        assertThrows(IllegalArgumentException.class, () -> service.getTemplateById("tpl-1", " "));
        assertThrows(IllegalArgumentException.class, () -> service.createTemplate("user-1", null));

        WorkoutTemplateRequest blankName = buildRequest("   ", ActivityType.RUNNING, 30, 300);
        assertThrows(IllegalArgumentException.class, () -> service.createTemplate("user-1", blankName));

        WorkoutTemplateRequest badDuration = buildRequest("Run", ActivityType.RUNNING, 0, 300);
        assertThrows(IllegalArgumentException.class, () -> service.createTemplate("user-1", badDuration));

        WorkoutTemplateRequest badCalories = buildRequest("Run", ActivityType.RUNNING, 30, -1);
        assertThrows(IllegalArgumentException.class, () -> service.createTemplate("user-1", badCalories));

        StartTemplateLogRequest badOverrideDuration = new StartTemplateLogRequest();
        badOverrideDuration.setDuration(0);
        assertThrows(IllegalArgumentException.class,
                () -> service.startLogFromTemplate("tpl-1", "user-1", badOverrideDuration));

        StartTemplateLogRequest badOverrideCalories = new StartTemplateLogRequest();
        badOverrideCalories.setCaloriesBurned(-5);
        assertThrows(IllegalArgumentException.class,
                () -> service.startLogFromTemplate("tpl-1", "user-1", badOverrideCalories));

        verifyNoInteractions(repository, activityService);
    }

    @Test
    void enforcesSystemTemplateAndOwnershipAuthorizationAndNotFound() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        ActivityInterface activityService = mock(ActivityInterface.class);
        WorkoutTemplateService service = createService(repository, activityService);

        WorkoutTemplate systemTemplate = WorkoutTemplate.builder()
                .id("sys-1").userId(null).systemCode("SYS_30M_HIIT").systemTemplate(true)
                .name("30m HIIT").type(ActivityType.HIIT).defaultDuration(30).estimatedCalories(380)
                .build();
        WorkoutTemplate otherUserTemplate = WorkoutTemplate.builder()
                .id("per-other").userId("user-2").systemTemplate(false)
                .name("User 2 Plan").type(ActivityType.YOGA).defaultDuration(20).estimatedCalories(100)
                .build();

        when(repository.findById("sys-1")).thenReturn(Optional.of(systemTemplate));
        when(repository.findById("per-other")).thenReturn(Optional.of(otherUserTemplate));
        when(repository.findById("missing")).thenReturn(Optional.empty());

        WorkoutTemplateRequest updateReq = buildRequest("Hacked", ActivityType.HIIT, 10, 100);

        // System template readable by any user, never modifiable or deletable
        assertEquals("sys-1", service.getTemplateById("sys-1", "user-1").data().id());

        TemplateAccessDeniedException putSystemEx = assertThrows(
                TemplateAccessDeniedException.class,
                () -> service.updateTemplate("sys-1", "user-1", updateReq)
        );
        assertEquals("System templates cannot be modified or deleted", putSystemEx.getMessage());

        TemplateAccessDeniedException deleteSystemEx = assertThrows(
                TemplateAccessDeniedException.class,
                () -> service.deleteTemplate("sys-1", "user-1")
        );
        assertEquals("System templates cannot be modified or deleted", deleteSystemEx.getMessage());

        // Another user's personal template forbidden on GET, PUT, DELETE, startLogFromTemplate
        assertThrows(TemplateAccessDeniedException.class, () -> service.getTemplateById("per-other", "user-1"));
        assertThrows(TemplateAccessDeniedException.class, () -> service.updateTemplate("per-other", "user-1", updateReq));
        assertThrows(TemplateAccessDeniedException.class, () -> service.deleteTemplate("per-other", "user-1"));
        assertThrows(TemplateAccessDeniedException.class,
                () -> service.startLogFromTemplate("per-other", "user-1", null));

        // 404 on missing template
        assertThrows(TemplateNotFoundException.class, () -> service.getTemplateById("missing", "user-1"));
        assertThrows(TemplateNotFoundException.class, () -> service.updateTemplate("missing", "user-1", updateReq));
        assertThrows(TemplateNotFoundException.class, () -> service.deleteTemplate("missing", "user-1"));
        assertThrows(TemplateNotFoundException.class, () -> service.startLogFromTemplate("missing", "user-1", null));

        verify(repository, never()).save(any());
        verify(repository, never()).delete(any());
        verifyNoInteractions(activityService);
    }

    @Test
    void startLogFromTemplateUsesDefaultsMergesOverridesWithoutMutatingTemplateAndPropagatesErrors() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        ActivityInterface activityService = mock(ActivityInterface.class);
        WorkoutTemplateService service = createService(repository, activityService);

        Map<String, Object> templateMetrics = new LinkedHashMap<>();
        templateMetrics.put("rounds", 6);
        templateMetrics.put("difficulty", "INTERMEDIATE");

        WorkoutTemplate systemTemplate = WorkoutTemplate.builder()
                .id("sys-hiit")
                .userId(null)
                .systemCode("SYS_30M_HIIT")
                .systemTemplate(true)
                .name("30m HIIT")
                .type(ActivityType.HIIT)
                .defaultDuration(30)
                .estimatedCalories(380)
                .defaultMetrics(templateMetrics)
                .build();

        when(repository.findById("sys-hiit")).thenReturn(Optional.of(systemTemplate));

        ActivityResponse trackedResponse = new ActivityResponse();
        trackedResponse.setId("act-1");
        trackedResponse.setUserId("user-1");
        trackedResponse.setType(ActivityType.HIIT);
        trackedResponse.setDuration(30);
        trackedResponse.setCaloriesBurned(380);
        when(activityService.trackActivity(any(ActivityRequest.class)))
                .thenReturn(ApiResponse.success("Activity tracked successfully", trackedResponse));

        // 1) Default quick-start without override request
        ApiResponse<ActivityResponse> defaultResult = service.startLogFromTemplate("sys-hiit", " user-1 ", null);
        assertTrue(defaultResult.success());
        assertEquals("act-1", defaultResult.data().getId());

        ArgumentCaptor<ActivityRequest> captor = ArgumentCaptor.forClass(ActivityRequest.class);
        verify(activityService).trackActivity(captor.capture());
        ActivityRequest firstReq = captor.getValue();
        assertEquals("user-1", firstReq.getUserId());
        assertEquals(ActivityType.HIIT, firstReq.getType());
        assertEquals(30, firstReq.getDuration());
        assertEquals(380, firstReq.getCaloriesBurned());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 30), firstReq.getStartTime());
        assertEquals(6, firstReq.getAdditionalMetrics().get("rounds"));
        assertEquals("INTERMEDIATE", firstReq.getAdditionalMetrics().get("difficulty"));
        assertEquals("sys-hiit", firstReq.getAdditionalMetrics().get("templateId"));
        assertEquals("30m HIIT", firstReq.getAdditionalMetrics().get("templateName"));

        // Template defaultMetrics must remain untouched
        assertFalse(systemTemplate.getDefaultMetrics().containsKey("templateId"));
        assertEquals(2, systemTemplate.getDefaultMetrics().size());

        // 2) Override request overlays fields and metrics without mutating template
        StartTemplateLogRequest override = new StartTemplateLogRequest();
        override.setDuration(40);
        override.setCaloriesBurned(460);
        LocalDateTime customStart = LocalDateTime.of(2026, 6, 15, 7, 15);
        override.setStartTime(customStart);
        Map<String, Object> extraMetrics = new LinkedHashMap<>();
        extraMetrics.put("rounds", 8);
        extraMetrics.put("heartRateAvg", 158);
        override.setAdditionalMetrics(extraMetrics);

        service.startLogFromTemplate("sys-hiit", "user-1", override);

        verify(activityService, org.mockito.Mockito.times(2)).trackActivity(captor.capture());
        ActivityRequest secondReq = captor.getValue();
        assertEquals(40, secondReq.getDuration());
        assertEquals(460, secondReq.getCaloriesBurned());
        assertEquals(customStart, secondReq.getStartTime());
        assertEquals(8, secondReq.getAdditionalMetrics().get("rounds"));
        assertEquals(158, secondReq.getAdditionalMetrics().get("heartRateAvg"));
        assertEquals("INTERMEDIATE", secondReq.getAdditionalMetrics().get("difficulty"));
        assertEquals("sys-hiit", secondReq.getAdditionalMetrics().get("templateId"));
        assertEquals("30m HIIT", secondReq.getAdditionalMetrics().get("templateName"));
        assertEquals(6, systemTemplate.getDefaultMetrics().get("rounds"));

        // 3) Propagates error envelope if trackActivity rejects invalid user ID
        when(activityService.trackActivity(any(ActivityRequest.class)))
                .thenReturn(ApiResponse.error("Invalid user ID: unknown-user"));
        ApiResponse<ActivityResponse> errorResult = service.startLogFromTemplate("sys-hiit", "unknown-user", null);
        assertFalse(errorResult.success());
        assertEquals("Invalid user ID: unknown-user", errorResult.message());
    }
}
