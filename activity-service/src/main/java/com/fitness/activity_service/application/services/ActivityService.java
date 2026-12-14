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
import com.fitness.activity_service.application.interfaces.ActivityInterface;
import com.fitness.activity_service.application.interfaces.WorkoutGoalInterface;
import com.fitness.activity_service.application.mapper.ActivityMapper;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.BadgeCode;
import com.fitness.activity_service.domain.models.NotificationType;
import com.fitness.activity_service.domain.models.UserAchievement;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import com.fitness.common.events.NotificationEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ActivityService implements ActivityInterface {
    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "startTime", "createdAt", "duration", "caloriesBurned", "type");
    private static final String CSV_HEADER =
            "id,userId,type,duration,caloriesBurned,startTime,createdAt,updatedAt,additionalMetrics\n";

    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final UserValidationService userValidationService;
    private final RabbitTemplate rabbitTemplate;
    private final AchievementInterface achievementService;
    private final WorkoutGoalInterface workoutGoalService;
    private final NotificationEventPublisher notificationEventPublisher;

    @Value("${rabbitmq.exchange.name}")
    private  String exchange;
    @Value("${rabbitmq.routing.key}")
    private String routingKey;
    @Value("${rabbitmq.deleted.routing.key:activity.deleted}")
    private String deletedRoutingKey;

    @Autowired
    public ActivityService(
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            UserValidationService userValidationService,
            RabbitTemplate rabbitTemplate,
            AchievementInterface achievementService,
            WorkoutGoalInterface workoutGoalService,
            NotificationEventPublisher notificationEventPublisher
    ) {
        this.activityRepository = activityRepository;
        this.activityMapper = activityMapper;
        this.userValidationService = userValidationService;
        this.rabbitTemplate = rabbitTemplate;
        this.achievementService = achievementService;
        this.workoutGoalService = workoutGoalService;
        this.notificationEventPublisher = notificationEventPublisher;
    }

    public ActivityService(
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            UserValidationService userValidationService,
            RabbitTemplate rabbitTemplate,
            AchievementInterface achievementService
    ) {
        this(activityRepository, activityMapper, userValidationService, rabbitTemplate,
                achievementService, null, null);
    }

    public ActivityService(
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            UserValidationService userValidationService,
            RabbitTemplate rabbitTemplate
    ) {
        this(activityRepository, activityMapper, userValidationService, rabbitTemplate,
                null, null, null);
    }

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

        if (achievementService != null) {
            try {
                List<UserAchievement> awarded = achievementService.evaluateAndAward(saved.getUserId(), saved);
                publishBadgeNotifications(saved, awarded);
            } catch (Exception e) {
                log.warn("Failed to evaluate achievements for user {}: {}", saved.getUserId(), e.getMessage());
            }
        }

        if (workoutGoalService != null && notificationEventPublisher != null) {
            try {
                ApiResponse<List<GoalProgressResponse>> progressResp =
                        workoutGoalService.getCurrentProgress(saved.getUserId(), "UTC");
                if (progressResp != null && progressResp.success() && progressResp.data() != null) {
                    for (GoalProgressResponse progress : progressResp.data()) {
                        if (progress != null && progress.achieved()) {
                            publishGoalAchievedNotification(saved, progress);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to evaluate goal notifications for user {}: {}", saved.getUserId(), e.getMessage());
            }
        }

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
    public ApiResponse<ActivityPageResponse> getUserActivities(String userId, ActivityFilterRequest filter) {
        String trimmedUserId = requireUserId(userId);
        ActivityFilterRequest safeFilter = filter != null
                ? filter
                : new ActivityFilterRequest(null, null, null, null, null, null, null);

        int pageIndex = safeFilter.page() != null ? safeFilter.page() : DEFAULT_PAGE;
        if (pageIndex < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }

        int pageSize = safeFilter.size() != null ? safeFilter.size() : DEFAULT_SIZE;
        if (pageSize < 1 || pageSize > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }

        SortSpec sortSpec = parseSort(safeFilter.sort());
        ActivityType parsedType = parseActivityType(safeFilter.type());
        LocalDate from = safeFilter.from();
        LocalDate to = safeFilter.to();
        validateDateRange(from, to);

        List<Activity> filtered = fetchFilterAndSort(
                trimmedUserId, parsedType, from, to, safeFilter.keyword(), sortSpec);

        long totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
        long offset = (long) pageIndex * pageSize;
        List<Activity> pageSlice = offset >= totalElements
                ? List.of()
                : filtered.subList((int) offset, (int) Math.min(offset + pageSize, totalElements));

        boolean hasNext = ((long) pageIndex + 1) < totalPages;
        boolean hasPrevious = pageIndex > 0;

        List<ActivityResponse> content = activityMapper.toResponses(pageSlice);
        return ApiResponse.success(new ActivityPageResponse(
                content,
                pageIndex,
                pageSize,
                totalElements,
                totalPages,
                hasNext,
                hasPrevious
        ));
    }

    @Override
    public String exportActivitiesCsv(String userId, String format, ActivityFilterRequest filter) {
        String trimmedUserId = requireUserId(userId);
        String normalizedFormat = (format == null || format.isBlank())
                ? "csv"
                : format.trim().toLowerCase(Locale.ROOT);
        if (!"csv".equals(normalizedFormat)) {
            throw new IllegalArgumentException("Unsupported export format. Allowed values: csv");
        }

        ActivityFilterRequest safeFilter = filter != null
                ? filter
                : new ActivityFilterRequest(null, null, null, null, null, null, null);

        SortSpec sortSpec = parseSort(safeFilter.sort());
        ActivityType parsedType = parseActivityType(safeFilter.type());
        LocalDate from = safeFilter.from();
        LocalDate to = safeFilter.to();
        validateDateRange(from, to);

        List<Activity> filtered = fetchFilterAndSort(
                trimmedUserId, parsedType, from, to, safeFilter.keyword(), sortSpec);

        StringBuilder csv = new StringBuilder(CSV_HEADER);
        for (Activity activity : filtered) {
            csv.append(formatCsvRow(activity)).append('\n');
        }
        return csv.toString();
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

    private String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        return userId.trim();
    }

    private SortSpec parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return new SortSpec("startTime", false);
        }
        String[] parts = sort.trim().split(",", -1);
        if (parts.length > 2) {
            throw new IllegalArgumentException("Invalid sort format. Expected 'field,direction'");
        }
        String field = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new IllegalArgumentException(
                    "Invalid sort field. Allowed values: startTime, createdAt, duration, caloriesBurned, type");
        }
        boolean ascending = false;
        if (parts.length == 2) {
            String dir = parts[1].trim().toLowerCase(Locale.ROOT);
            if ("asc".equals(dir)) {
                ascending = true;
            } else if (!"desc".equals(dir)) {
                throw new IllegalArgumentException("Invalid sort direction. Allowed values: asc, desc");
            }
        }
        return new SortSpec(field, ascending);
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

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from date must not be after to date");
        }
    }

    private List<Activity> fetchFilterAndSort(
            String trimmedUserId,
            ActivityType parsedType,
            LocalDate from,
            LocalDate to,
            String keyword,
            SortSpec sortSpec) {
        List<Activity> raw = parsedType != null
                ? activityRepository.findByUserIdAndTypeOrderByStartTimeDesc(trimmedUserId, parsedType)
                : activityRepository.findByUserIdOrderByStartTimeDesc(trimmedUserId);
        List<Activity> source = raw != null ? raw : List.of();

        String normalizedKeyword = (keyword == null || keyword.isBlank())
                ? null
                : keyword.trim().toLowerCase(Locale.ROOT);

        List<Activity> filtered = new ArrayList<>();
        for (Activity activity : source) {
            if (activity != null && matchesFilter(activity, from, to, normalizedKeyword)) {
                filtered.add(activity);
            }
        }
        filtered.sort(buildComparator(sortSpec));
        return filtered;
    }

    private boolean matchesFilter(Activity activity, LocalDate from, LocalDate to, String normalizedKeyword) {
        if (from != null || to != null) {
            LocalDateTime effectiveTime = activity.getStartTime() != null
                    ? activity.getStartTime()
                    : activity.getCreatedAt();
            LocalDate activityDate = effectiveTime != null ? effectiveTime.toLocalDate() : null;
            if (from != null && (activityDate == null || activityDate.isBefore(from))) {
                return false;
            }
            if (to != null && (activityDate == null || activityDate.isAfter(to))) {
                return false;
            }
        }
        return normalizedKeyword == null || matchesKeyword(activity, normalizedKeyword);
    }

    private boolean matchesKeyword(Activity activity, String normalizedKeyword) {
        if (activity.getId() != null && activity.getId().toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
            return true;
        }
        if (activity.getType() != null && activity.getType().name().toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
            return true;
        }
        Map<String, Object> metrics = activity.getAdditionalMetrics();
        if (metrics == null || metrics.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, Object> entry : metrics.entrySet()) {
            if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
                return true;
            }
            if (entry.getValue() != null
                    && String.valueOf(entry.getValue()).toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
                return true;
            }
        }
        return false;
    }

    private Comparator<Activity> buildComparator(SortSpec sortSpec) {
        Comparator<Activity> primary = switch (sortSpec.field()) {
            case "startTime" -> Comparator.comparing(Activity::getStartTime, directedNullsLast(sortSpec.ascending()));
            case "createdAt" -> Comparator.comparing(Activity::getCreatedAt, directedNullsLast(sortSpec.ascending()));
            case "duration" -> Comparator.comparing(Activity::getDuration, directedNullsLast(sortSpec.ascending()));
            case "caloriesBurned" ->
                    Comparator.comparing(Activity::getCaloriesBurned, directedNullsLast(sortSpec.ascending()));
            case "type" -> Comparator.comparing(
                    a -> a.getType() != null ? a.getType().name() : null,
                    directedNullsLast(sortSpec.ascending()));
            default -> throw new IllegalStateException("Unexpected sort field: " + sortSpec.field());
        };
        Comparator<Activity> tieBreaker = Comparator
                .comparing(Activity::getStartTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Activity::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        return primary.thenComparing(tieBreaker);
    }

    private static <T extends Comparable<? super T>> Comparator<T> directedNullsLast(boolean ascending) {
        Comparator<T> order = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return Comparator.nullsLast(order);
    }

    private static String formatCsvRow(Activity activity) {
        String id = escapeCsvText(activity.getId());
        String userId = escapeCsvText(activity.getUserId());
        String type = escapeCsvText(activity.getType() != null ? activity.getType().name() : "");
        String duration = activity.getDuration() != null ? String.valueOf(activity.getDuration()) : "";
        String caloriesBurned = activity.getCaloriesBurned() != null ? String.valueOf(activity.getCaloriesBurned()) : "";
        String startTime = activity.getStartTime() != null ? activity.getStartTime().toString() : "";
        String createdAt = activity.getCreatedAt() != null ? activity.getCreatedAt().toString() : "";
        String updatedAt = activity.getUpdatedAt() != null ? activity.getUpdatedAt().toString() : "";
        String additionalMetrics = escapeCsvText(formatAdditionalMetrics(activity.getAdditionalMetrics()));
        return String.join(",",
                id, userId, type, duration, caloriesBurned, startTime, createdAt, updatedAt, additionalMetrics);
    }

    private static String formatAdditionalMetrics(Map<String, Object> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return "";
        }
        return metrics.entrySet().stream()
                .filter(entry -> entry.getKey() != null)
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + (entry.getValue() != null ? String.valueOf(entry.getValue()) : ""))
                .collect(Collectors.joining("; "));
    }

    private static String escapeCsvText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String value = raw;
        String stripped = value.stripLeading();
        if (isCsvFormulaTrigger(value.charAt(0))
                || (!stripped.isEmpty() && isCsvFormulaTrigger(stripped.charAt(0)))) {
            value = "'" + value;
        }
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private void publishBadgeNotifications(Activity saved, List<UserAchievement> awarded) {
        if (notificationEventPublisher == null || awarded == null || awarded.isEmpty()) {
            return;
        }
        for (UserAchievement achievement : awarded) {
            if (achievement == null || achievement.getBadgeCode() == null) {
                continue;
            }
            BadgeCode badge = achievement.getBadgeCode();
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("badgeCode", badge.name());
            metadata.put("category", badge.getCategory());
            if (saved.getId() != null) {
                metadata.put("activityId", saved.getId());
            }
            notificationEventPublisher.publish(new NotificationEvent(
                    saved.getUserId(),
                    NotificationType.BADGE_UNLOCKED.name(),
                    "Badge Unlocked: " + badge.getTitle(),
                    badge.getDescription(),
                    badge.name(),
                    metadata
            ));
        }
    }

    private void publishGoalAchievedNotification(Activity saved, GoalProgressResponse progress) {
        String periodLabel = progress.period() != null
                ? progress.period().name().toLowerCase(Locale.ROOT)
                : "current";
        String metricLabel = progress.metric() != null
                ? progress.metric().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                : "workout";
        String message = "You achieved your " + periodLabel + " " + metricLabel
                + " goal (" + progress.currentValue() + "/" + progress.targetValue() + ").";
        String referenceId = (progress.goalId() != null && !progress.goalId().isBlank() && progress.periodStart() != null)
                ? progress.goalId().trim() + ":" + progress.periodStart()
                : null;

        Map<String, Object> metadata = new LinkedHashMap<>();
        if (progress.goalId() != null) {
            metadata.put("goalId", progress.goalId());
        }
        if (progress.period() != null) {
            metadata.put("period", progress.period().name());
        }
        if (progress.metric() != null) {
            metadata.put("metric", progress.metric().name());
        }
        metadata.put("targetValue", progress.targetValue());
        metadata.put("currentValue", progress.currentValue());
        if (progress.periodStart() != null) {
            metadata.put("periodStart", progress.periodStart().toString());
        }
        if (saved.getId() != null) {
            metadata.put("activityId", saved.getId());
        }

        notificationEventPublisher.publish(new NotificationEvent(
                saved.getUserId(),
                NotificationType.GOAL_ACHIEVED.name(),
                "Workout Goal Achieved!",
                message,
                referenceId,
                metadata
        ));
    }

    private static boolean isCsvFormulaTrigger(char ch) {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r';
    }

    private record SortSpec(String field, boolean ascending) {
    }
}
