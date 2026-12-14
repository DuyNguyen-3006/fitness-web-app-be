package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.activity.ActivityRequest;
import com.fitness.activity_service.application.dto.activity.ActivityResponse;
import com.fitness.activity_service.application.dto.template.StartTemplateLogRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateRequest;
import com.fitness.activity_service.application.dto.template.WorkoutTemplateResponse;
import com.fitness.activity_service.application.exceptions.TemplateAccessDeniedException;
import com.fitness.activity_service.application.exceptions.TemplateNotFoundException;
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.application.interfaces.WorkoutTemplateInterface;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.WorkoutTemplate;
import com.fitness.activity_service.infrastructure.repositories.WorkoutTemplateRepository;
import com.fitness.common.api.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class WorkoutTemplateService implements WorkoutTemplateInterface {

    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final int MAX_DURATION_MINUTES = 1440;
    private static final int MAX_CALORIES = 20000;

    private final WorkoutTemplateRepository workoutTemplateRepository;
    private final ActivityInterface activityService;
    private final Clock clock;

    @Autowired
    public WorkoutTemplateService(
            WorkoutTemplateRepository workoutTemplateRepository,
            ActivityInterface activityService
    ) {
        this(workoutTemplateRepository, activityService, Clock.systemUTC());
    }

    public WorkoutTemplateService(
            WorkoutTemplateRepository workoutTemplateRepository,
            ActivityInterface activityService,
            Clock clock
    ) {
        this.workoutTemplateRepository = workoutTemplateRepository;
        this.activityService = activityService;
        this.clock = clock;
    }

    @Override
    public ApiResponse<List<WorkoutTemplateResponse>> getTemplates(String userId, String scope, String type) {
        String trimmedUserId = requireUserId(userId);
        String normalizedScope = normalizeScope(scope);
        ActivityType parsedType = parseActivityType(type);

        List<WorkoutTemplate> rawTemplates = switch (normalizedScope) {
            case "system" -> workoutTemplateRepository.findBySystemTemplateTrueOrderByNameAsc();
            case "personal" -> workoutTemplateRepository.findByUserIdOrderByCreatedAtDesc(trimmedUserId);
            default -> workoutTemplateRepository
                    .findBySystemTemplateTrueOrUserIdOrderBySystemTemplateDescCreatedAtDesc(trimmedUserId);
        };

        if (rawTemplates == null || rawTemplates.isEmpty()) {
            return ApiResponse.success(List.of());
        }

        List<WorkoutTemplateResponse> responses = new ArrayList<>(rawTemplates.size());
        for (WorkoutTemplate template : rawTemplates) {
            if (template == null) {
                continue;
            }
            if (parsedType != null && template.getType() != parsedType) {
                continue;
            }
            responses.add(toResponse(template));
        }
        return ApiResponse.success(responses);
    }

    @Override
    public ApiResponse<WorkoutTemplateResponse> getTemplateById(String templateId, String userId) {
        String trimmedTemplateId = requireTemplateId(templateId);
        String trimmedUserId = requireUserId(userId);

        WorkoutTemplate template = workoutTemplateRepository.findById(trimmedTemplateId)
                .orElseThrow(TemplateNotFoundException::new);
        ensureVisibleToUser(template, trimmedUserId);
        return ApiResponse.success(toResponse(template));
    }

    @Override
    public ApiResponse<WorkoutTemplateResponse> createTemplate(String userId, WorkoutTemplateRequest request) {
        String trimmedUserId = requireUserId(userId);
        validateTemplateRequest(request);

        LocalDateTime now = LocalDateTime.now(clock);
        WorkoutTemplate template = WorkoutTemplate.builder()
                .userId(trimmedUserId)
                .systemCode(null)
                .systemTemplate(false)
                .name(request.getName().trim())
                .description(normalizeDescription(request.getDescription()))
                .type(request.getType())
                .defaultDuration(request.getDefaultDuration())
                .estimatedCalories(request.getEstimatedCalories())
                .defaultMetrics(copyMetrics(request.getDefaultMetrics()))
                .createdAt(now)
                .updatedAt(now)
                .build();

        WorkoutTemplate saved = workoutTemplateRepository.save(template);
        return ApiResponse.success("Workout template created successfully", toResponse(saved));
    }

    @Override
    public ApiResponse<WorkoutTemplateResponse> updateTemplate(
            String templateId,
            String userId,
            WorkoutTemplateRequest request
    ) {
        String trimmedTemplateId = requireTemplateId(templateId);
        String trimmedUserId = requireUserId(userId);
        validateTemplateRequest(request);

        WorkoutTemplate existing = workoutTemplateRepository.findById(trimmedTemplateId)
                .orElseThrow(TemplateNotFoundException::new);
        ensureMutableByOwner(existing, trimmedUserId);

        existing.setName(request.getName().trim());
        existing.setDescription(normalizeDescription(request.getDescription()));
        existing.setType(request.getType());
        existing.setDefaultDuration(request.getDefaultDuration());
        existing.setEstimatedCalories(request.getEstimatedCalories());
        existing.setDefaultMetrics(copyMetrics(request.getDefaultMetrics()));
        existing.setUpdatedAt(LocalDateTime.now(clock));

        WorkoutTemplate saved = workoutTemplateRepository.save(existing);
        return ApiResponse.success("Workout template updated successfully", toResponse(saved));
    }

    @Override
    public ApiResponse<Void> deleteTemplate(String templateId, String userId) {
        String trimmedTemplateId = requireTemplateId(templateId);
        String trimmedUserId = requireUserId(userId);

        WorkoutTemplate existing = workoutTemplateRepository.findById(trimmedTemplateId)
                .orElseThrow(TemplateNotFoundException::new);
        ensureMutableByOwner(existing, trimmedUserId);

        workoutTemplateRepository.delete(existing);
        return ApiResponse.success("Workout template deleted successfully", null);
    }

    @Override
    public ApiResponse<ActivityResponse> startLogFromTemplate(
            String templateId,
            String userId,
            StartTemplateLogRequest overrideRequest
    ) {
        String trimmedTemplateId = requireTemplateId(templateId);
        String trimmedUserId = requireUserId(userId);
        validateStartOverride(overrideRequest);

        WorkoutTemplate template = workoutTemplateRepository.findById(trimmedTemplateId)
                .orElseThrow(TemplateNotFoundException::new);
        ensureVisibleToUser(template, trimmedUserId);

        Integer duration = overrideRequest != null && overrideRequest.getDuration() != null
                ? overrideRequest.getDuration()
                : template.getDefaultDuration();
        Integer caloriesBurned = overrideRequest != null && overrideRequest.getCaloriesBurned() != null
                ? overrideRequest.getCaloriesBurned()
                : template.getEstimatedCalories();
        LocalDateTime startTime = overrideRequest != null && overrideRequest.getStartTime() != null
                ? overrideRequest.getStartTime()
                : LocalDateTime.now(clock);

        Map<String, Object> mergedMetrics = new LinkedHashMap<>();
        copyNonNullKeys(template.getDefaultMetrics(), mergedMetrics);
        if (overrideRequest != null) {
            copyNonNullKeys(overrideRequest.getAdditionalMetrics(), mergedMetrics);
        }
        mergedMetrics.put("templateId", template.getId());
        mergedMetrics.put("templateName", template.getName());

        ActivityRequest activityRequest = new ActivityRequest();
        activityRequest.setUserId(trimmedUserId);
        activityRequest.setType(template.getType());
        activityRequest.setDuration(duration);
        activityRequest.setCaloriesBurned(caloriesBurned);
        activityRequest.setStartTime(startTime);
        activityRequest.setAdditionalMetrics(mergedMetrics);

        return activityService.trackActivity(activityRequest);
    }

    private void ensureVisibleToUser(WorkoutTemplate template, String trimmedUserId) {
        if (!template.isSystemTemplate() && !trimmedUserId.equals(template.getUserId())) {
            throw new TemplateAccessDeniedException();
        }
    }

    private void ensureMutableByOwner(WorkoutTemplate template, String trimmedUserId) {
        if (template.isSystemTemplate()) {
            throw new TemplateAccessDeniedException("System templates cannot be modified or deleted");
        }
        if (!trimmedUserId.equals(template.getUserId())) {
            throw new TemplateAccessDeniedException();
        }
    }

    private WorkoutTemplateResponse toResponse(WorkoutTemplate template) {
        return new WorkoutTemplateResponse(
                template.getId(),
                template.getUserId(),
                template.getSystemCode(),
                template.isSystemTemplate(),
                template.getName(),
                template.getDescription(),
                template.getType(),
                template.getDefaultDuration(),
                template.getEstimatedCalories(),
                copyMetrics(template.getDefaultMetrics()),
                template.getCreatedAt(),
                template.getUpdatedAt()
        );
    }

    private String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        return userId.trim();
    }

    private String requireTemplateId(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            throw new IllegalArgumentException("Template ID is required");
        }
        return templateId.trim();
    }

    private String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return "all";
        }
        String normalized = scope.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "all", "system", "personal" -> normalized;
            default -> throw new IllegalArgumentException(
                    "Invalid scope '" + scope + "'. Allowed values: all, system, personal");
        };
    }

    private ActivityType parseActivityType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        try {
            return ActivityType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid activity type: " + type);
        }
    }

    private void validateTemplateRequest(WorkoutTemplateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Workout template request is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Template name is required");
        }
        if (request.getName().trim().length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Template name must be at most " + MAX_NAME_LENGTH + " characters");
        }
        if (request.getDescription() != null && request.getDescription().trim().length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException(
                    "Description must be at most " + MAX_DESCRIPTION_LENGTH + " characters");
        }
        if (request.getType() == null) {
            throw new IllegalArgumentException("Activity type is required");
        }
        if (request.getDefaultDuration() == null || request.getDefaultDuration() <= 0) {
            throw new IllegalArgumentException("Default duration must be greater than 0");
        }
        if (request.getDefaultDuration() > MAX_DURATION_MINUTES) {
            throw new IllegalArgumentException(
                    "Default duration must be at most " + MAX_DURATION_MINUTES + " minutes");
        }
        if (request.getEstimatedCalories() == null || request.getEstimatedCalories() < 0) {
            throw new IllegalArgumentException("Estimated calories must be 0 or greater");
        }
        if (request.getEstimatedCalories() > MAX_CALORIES) {
            throw new IllegalArgumentException("Estimated calories must be at most " + MAX_CALORIES);
        }
    }

    private void validateStartOverride(StartTemplateLogRequest overrideRequest) {
        if (overrideRequest == null) {
            return;
        }
        if (overrideRequest.getDuration() != null) {
            if (overrideRequest.getDuration() <= 0) {
                throw new IllegalArgumentException("Duration must be greater than 0");
            }
            if (overrideRequest.getDuration() > MAX_DURATION_MINUTES) {
                throw new IllegalArgumentException("Duration must be at most " + MAX_DURATION_MINUTES + " minutes");
            }
        }
        if (overrideRequest.getCaloriesBurned() != null) {
            if (overrideRequest.getCaloriesBurned() < 0) {
                throw new IllegalArgumentException("Calories burned must be 0 or greater");
            }
            if (overrideRequest.getCaloriesBurned() > MAX_CALORIES) {
                throw new IllegalArgumentException("Calories burned must be at most " + MAX_CALORIES);
            }
        }
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }

    private Map<String, Object> copyMetrics(Map<String, Object> source) {
        if (source == null) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        copyNonNullKeys(source, copy);
        return copy;
    }

    private void copyNonNullKeys(Map<String, Object> source, Map<String, Object> target) {
        if (source == null) {
            return;
        }
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            if (entry.getKey() != null) {
                target.put(entry.getKey(), entry.getValue());
            }
        }
    }
}
