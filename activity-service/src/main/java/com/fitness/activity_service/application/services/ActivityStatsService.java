package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.stats.ActivityStreakResponse;
import com.fitness.activity_service.application.dto.stats.ActivitySummaryResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTimeseriesResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTypeBreakdown;
import com.fitness.activity_service.application.dto.stats.HeatmapDay;
import com.fitness.activity_service.application.dto.stats.PersonalRecordMetric;
import com.fitness.activity_service.application.dto.stats.PersonalRecordResponse;
import com.fitness.activity_service.application.dto.stats.TimeseriesPoint;
import com.fitness.activity_service.application.interfaces.ActivityStatsInterface;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

@Service
public class ActivityStatsService implements ActivityStatsInterface {

    private static final int DAILY_MAX_DAYS = 366;
    private static final int WEEKLY_MAX_DAYS = 1826;
    private static final int HEATMAP_DAYS = 90;

    private final ActivityRepository activityRepository;
    private final Clock clock;

    @Autowired
    public ActivityStatsService(ActivityRepository activityRepository) {
        this(activityRepository, Clock.systemUTC());
    }

    public ActivityStatsService(ActivityRepository activityRepository, Clock clock) {
        this.activityRepository = activityRepository;
        this.clock = clock;
    }

    @Override
    public ApiResponse<ActivitySummaryResponse> getSummary(String userId, String period, String timezone) {
        String trimmedUserId = requireUserId(userId);
        ResolvedZone zone = resolveZone(timezone);
        String normalizedPeriod = normalizePeriod(period);
        List<Activity> activities = loadActivities(trimmedUserId);

        LocalDate today = LocalDate.now(clock.withZone(zone.zoneId()));
        LocalDate boundedFromDate = switch (normalizedPeriod) {
            case "7d" -> today.minusDays(6);
            case "30d" -> today.minusDays(29);
            case "90d" -> today.minusDays(89);
            case "all" -> null;
            default -> throw new IllegalArgumentException("Invalid period. Allowed values: 7d, 30d, 90d, all");
        };
        LocalDate toDate = today;

        long totalActivities = 0L;
        int totalDurationMinutes = 0;
        int totalCaloriesBurned = 0;
        LocalDate earliestAllDate = null;
        LocalDate latestAllDate = null;
        Set<LocalDate> activeDates = new HashSet<>();
        EnumMap<ActivityType, MutableTotals> byTypeTotals = new EnumMap<>(ActivityType.class);

        for (Activity activity : activities) {
            if (activity == null) {
                continue;
            }
            LocalDate activityDate = toUserDate(effectiveTimestamp(activity), zone.zoneId());
            if (boundedFromDate != null) {
                if (activityDate == null || activityDate.isBefore(boundedFromDate) || activityDate.isAfter(toDate)) {
                    continue;
                }
            } else if (activityDate != null) {
                if (earliestAllDate == null || activityDate.isBefore(earliestAllDate)) {
                    earliestAllDate = activityDate;
                }
                if (latestAllDate == null || activityDate.isAfter(latestAllDate)) {
                    latestAllDate = activityDate;
                }
            }

            int duration = safeDuration(activity);
            int calories = safeCalories(activity);
            totalActivities++;
            totalDurationMinutes += duration;
            totalCaloriesBurned += calories;

            if (activityDate != null) {
                activeDates.add(activityDate);
            }

            if (activity.getType() != null) {
                byTypeTotals.computeIfAbsent(activity.getType(), ignored -> new MutableTotals())
                        .add(duration, calories);
            }
        }

        LocalDate effectiveFromDate = boundedFromDate != null ? boundedFromDate : earliestAllDate;
        LocalDate effectiveToDate = (boundedFromDate == null && latestAllDate != null && latestAllDate.isAfter(toDate))
                ? latestAllDate
                : toDate;
        double avgDuration = totalActivities == 0 ? 0.0 : round2((double) totalDurationMinutes / totalActivities);
        double avgCalories = totalActivities == 0 ? 0.0 : round2((double) totalCaloriesBurned / totalActivities);

        Map<ActivityType, ActivityTypeBreakdown> byType = new LinkedHashMap<>();
        for (Map.Entry<ActivityType, MutableTotals> entry : byTypeTotals.entrySet()) {
            MutableTotals totals = entry.getValue();
            byType.put(entry.getKey(), new ActivityTypeBreakdown(
                    totals.count,
                    totals.durationMinutes,
                    totals.caloriesBurned
            ));
        }

        ActivityType favoriteType = byType.entrySet().stream()
                .min(Comparator.<Map.Entry<ActivityType, ActivityTypeBreakdown>>comparingLong(
                                e -> e.getValue().count()).reversed()
                        .thenComparing(Comparator.<Map.Entry<ActivityType, ActivityTypeBreakdown>>comparingInt(
                                e -> e.getValue().totalDurationMinutes()).reversed())
                        .thenComparing(e -> e.getKey().name()))
                .map(Map.Entry::getKey)
                .orElse(null);

        return ApiResponse.success(new ActivitySummaryResponse(
                normalizedPeriod,
                zone.label(),
                effectiveFromDate,
                effectiveToDate,
                totalActivities,
                totalDurationMinutes,
                totalCaloriesBurned,
                avgDuration,
                avgCalories,
                activeDates.size(),
                favoriteType,
                byType
        ));
    }

    @Override
    public ApiResponse<ActivityTimeseriesResponse> getTimeseries(
            String userId,
            String granularity,
            LocalDate from,
            LocalDate to,
            String timezone
    ) {
        String trimmedUserId = requireUserId(userId);
        ResolvedZone zone = resolveZone(timezone);
        String normalizedGranularity = normalizeGranularity(granularity);

        LocalDate today = LocalDate.now(clock.withZone(zone.zoneId()));
        LocalDate toDate = to != null ? to : today;
        LocalDate fromDate = from != null ? from : defaultFromDate(normalizedGranularity, toDate);

        if (fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("from date must not be after to date");
        }

        long inclusiveDays = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
        if ("daily".equals(normalizedGranularity) && inclusiveDays > DAILY_MAX_DAYS) {
            throw new IllegalArgumentException("Daily timeseries range cannot exceed 366 days");
        }
        if ("weekly".equals(normalizedGranularity) && inclusiveDays > WEEKLY_MAX_DAYS) {
            throw new IllegalArgumentException("Weekly timeseries range cannot exceed 5 years");
        }

        List<Activity> activities = loadActivities(trimmedUserId);

        boolean isWeekly = "weekly".equals(normalizedGranularity);
        Map<LocalDate, MutableTotals> buckets = new HashMap<>();

        for (Activity activity : activities) {
            LocalDate activityDate = toUserDate(effectiveTimestamp(activity), zone.zoneId());
            if (activityDate == null || activityDate.isBefore(fromDate) || activityDate.isAfter(toDate)) {
                continue;
            }
            LocalDate bucketKey = isWeekly
                    ? activityDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    : activityDate;
            buckets.computeIfAbsent(bucketKey, ignored -> new MutableTotals())
                    .add(safeDuration(activity), safeCalories(activity));
        }

        List<TimeseriesPoint> points = new ArrayList<>();
        if (!isWeekly) {
            for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
                MutableTotals totals = buckets.get(d);
                points.add(new TimeseriesPoint(
                        d.toString(),
                        d,
                        d,
                        totals == null ? 0L : totals.count,
                        totals == null ? 0 : totals.durationMinutes,
                        totals == null ? 0 : totals.caloriesBurned
                ));
            }
        } else {
            LocalDate weekStart = fromDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            while (!weekStart.isAfter(toDate)) {
                LocalDate bucketEnd = weekStart.plusDays(6);
                String label = String.format("%d-W%02d",
                        weekStart.get(IsoFields.WEEK_BASED_YEAR),
                        weekStart.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
                MutableTotals totals = buckets.get(weekStart);
                points.add(new TimeseriesPoint(
                        label,
                        weekStart,
                        bucketEnd,
                        totals == null ? 0L : totals.count,
                        totals == null ? 0 : totals.durationMinutes,
                        totals == null ? 0 : totals.caloriesBurned
                ));
                weekStart = weekStart.plusWeeks(1);
            }
        }

        return ApiResponse.success(new ActivityTimeseriesResponse(
                normalizedGranularity,
                zone.label(),
                fromDate,
                toDate,
                points
        ));
    }

    @Override
    public ApiResponse<ActivityStreakResponse> getStreak(String userId, String timezone) {
        String trimmedUserId = requireUserId(userId);
        ResolvedZone zone = resolveZone(timezone);
        List<Activity> activities = loadActivities(trimmedUserId);
        LocalDate today = LocalDate.now(clock.withZone(zone.zoneId()));

        TreeSet<LocalDate> activeDates = new TreeSet<>();
        Map<LocalDate, MutableTotals> dailyTotals = new HashMap<>();

        for (Activity activity : activities) {
            LocalDate activityDate = toUserDate(effectiveTimestamp(activity), zone.zoneId());
            if (activityDate == null || activityDate.isAfter(today)) {
                continue;
            }
            activeDates.add(activityDate);
            dailyTotals.computeIfAbsent(activityDate, ignored -> new MutableTotals())
                    .add(safeDuration(activity), safeCalories(activity));
        }

        boolean activeToday = activeDates.contains(today);
        LocalDate lastActiveDate = activeDates.isEmpty() ? null : activeDates.last();

        int currentStreak = 0;
        LocalDate cursor = activeToday
                ? today
                : (activeDates.contains(today.minusDays(1)) ? today.minusDays(1) : null);
        while (cursor != null && activeDates.contains(cursor)) {
            currentStreak++;
            cursor = cursor.minusDays(1);
        }

        int longestStreak = 0;
        int runningStreak = 0;
        LocalDate previous = null;
        for (LocalDate date : activeDates) {
            if (previous != null && date.equals(previous.plusDays(1))) {
                runningStreak++;
            } else {
                runningStreak = 1;
            }
            if (runningStreak > longestStreak) {
                longestStreak = runningStreak;
            }
            previous = date;
        }

        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int activeDaysThisWeek = activeDates.subSet(weekStart, true, today, true).size();

        LocalDate heatmapStart = today.minusDays(HEATMAP_DAYS - 1L);
        List<HeatmapDay> heatmap = new ArrayList<>(HEATMAP_DAYS);
        for (LocalDate d = heatmapStart; !d.isAfter(today); d = d.plusDays(1)) {
            MutableTotals totals = dailyTotals.get(d);
            int count = totals == null ? 0 : (int) totals.count;
            int duration = totals == null ? 0 : totals.durationMinutes;
            int calories = totals == null ? 0 : totals.caloriesBurned;
            heatmap.add(new HeatmapDay(
                    d,
                    count,
                    duration,
                    calories,
                    computeIntensityLevel(count, duration)
            ));
        }

        return ApiResponse.success(new ActivityStreakResponse(
                zone.label(),
                currentStreak,
                longestStreak,
                activeDaysThisWeek,
                activeToday,
                lastActiveDate,
                heatmap
        ));
    }

    @Override
    public ApiResponse<List<PersonalRecordResponse>> getPersonalRecords(String userId, String timezone) {
        String trimmedUserId = requireUserId(userId);
        ResolvedZone zone = resolveZone(timezone);
        List<Activity> activities = loadActivities(trimmedUserId);

        EnumMap<ActivityType, List<Activity>> grouped = new EnumMap<>(ActivityType.class);
        for (Activity activity : activities) {
            if (activity != null && activity.getType() != null) {
                grouped.computeIfAbsent(activity.getType(), ignored -> new ArrayList<>()).add(activity);
            }
        }

        if (grouped.isEmpty()) {
            return ApiResponse.success(List.of());
        }

        List<PersonalRecordResponse> records = new ArrayList<>(grouped.size());
        for (Map.Entry<ActivityType, List<Activity>> entry : grouped.entrySet()) {
            List<Activity> group = entry.getValue();
            PersonalRecordMetric<Integer> longestDuration = selectBestRecord(
                    group,
                    activity -> (activity.getDuration() != null && activity.getDuration() > 0)
                            ? activity.getDuration()
                            : null,
                    zone.zoneId()
            );
            PersonalRecordMetric<Integer> highestCalories = selectBestRecord(
                    group,
                    activity -> (activity.getCaloriesBurned() != null && activity.getCaloriesBurned() > 0)
                            ? activity.getCaloriesBurned()
                            : null,
                    zone.zoneId()
            );
            PersonalRecordMetric<Double> highestDistanceKm = selectBestRecord(
                    group,
                    activity -> extractDistanceKm(activity.getAdditionalMetrics()),
                    zone.zoneId()
            );

            records.add(new PersonalRecordResponse(
                    entry.getKey(),
                    group.size(),
                    longestDuration,
                    highestCalories,
                    highestDistanceKm
            ));
        }

        return ApiResponse.success(records);
    }

    private String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("X-User-ID header is required");
        }
        return userId.trim();
    }

    private List<Activity> loadActivities(String trimmedUserId) {
        List<Activity> activities = activityRepository.findByUserIdOrderByStartTimeDesc(trimmedUserId);
        return activities == null ? List.of() : activities;
    }

    private ResolvedZone resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return new ResolvedZone(ZoneOffset.UTC, "UTC");
        }
        String trimmed = timezone.trim();
        try {
            ZoneId zoneId = ZoneId.of(trimmed);
            return new ResolvedZone(zoneId, zoneId.getId());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid timezone: " + timezone);
        }
    }

    private String normalizePeriod(String period) {
        if (period == null || period.isBlank()) {
            return "30d";
        }
        String normalized = period.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "7d", "30d", "90d", "all" -> normalized;
            default -> throw new IllegalArgumentException("Invalid period. Allowed values: 7d, 30d, 90d, all");
        };
    }

    private String normalizeGranularity(String granularity) {
        if (granularity == null || granularity.isBlank()) {
            return "daily";
        }
        String normalized = granularity.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "daily", "weekly" -> normalized;
            default -> throw new IllegalArgumentException("Invalid granularity. Allowed values: daily, weekly");
        };
    }

    private LocalDate defaultFromDate(String granularity, LocalDate toDate) {
        if ("daily".equals(granularity)) {
            return toDate.minusDays(29);
        }
        return toDate.minusWeeks(11).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private LocalDateTime effectiveTimestamp(Activity activity) {
        if (activity == null) {
            return null;
        }
        return activity.getStartTime() != null ? activity.getStartTime() : activity.getCreatedAt();
    }

    private LocalDate toUserDate(LocalDateTime effectiveTime, ZoneId zoneId) {
        if (effectiveTime == null) {
            return null;
        }
        return effectiveTime.atOffset(ZoneOffset.UTC).atZoneSameInstant(zoneId).toLocalDate();
    }

    private int safeDuration(Activity activity) {
        return activity.getDuration() != null ? Math.max(0, activity.getDuration()) : 0;
    }

    private int safeCalories(Activity activity) {
        return activity.getCaloriesBurned() != null ? Math.max(0, activity.getCaloriesBurned()) : 0;
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private int computeIntensityLevel(int count, int durationMinutes) {
        if (count == 0) {
            return 0;
        }
        if (durationMinutes < 30) {
            return 1;
        }
        if (durationMinutes < 60) {
            return 2;
        }
        if (durationMinutes < 90) {
            return 3;
        }
        return 4;
    }

    private Double extractDistanceKm(Map<String, Object> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return null;
        }
        Double fromDistanceKm = findMetricValueCaseInsensitive(metrics, "distanceKm");
        if (fromDistanceKm != null) {
            return fromDistanceKm;
        }
        return findMetricValueCaseInsensitive(metrics, "distance");
    }

    private Double findMetricValueCaseInsensitive(Map<String, Object> metrics, String targetKey) {
        for (Map.Entry<String, Object> entry : metrics.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(targetKey)) {
                Double parsed = parsePositiveDouble(entry.getValue());
                if (parsed != null) {
                    return parsed;
                }
            }
        }
        return null;
    }

    private Double parsePositiveDouble(Object value) {
        if (value == null) {
            return null;
        }
        double parsed;
        if (value instanceof Number number) {
            parsed = number.doubleValue();
        } else if (value instanceof String str) {
            String trimmed = str.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                parsed = Double.parseDouble(trimmed);
            } catch (NumberFormatException ex) {
                return null;
            }
        } else {
            return null;
        }
        if (!Double.isFinite(parsed) || parsed <= 0.0) {
            return null;
        }
        return parsed;
    }

    private <T extends Number & Comparable<T>> PersonalRecordMetric<T> selectBestRecord(
            List<Activity> activities,
            Function<Activity, T> valueExtractor,
            ZoneId zoneId
    ) {
        Activity bestActivity = null;
        T bestValue = null;
        LocalDateTime bestTime = null;

        for (Activity activity : activities) {
            T candidateValue = valueExtractor.apply(activity);
            if (candidateValue == null) {
                continue;
            }
            LocalDateTime candidateTime = effectiveTimestamp(activity);
            if (bestActivity == null || isBetterCandidate(
                    candidateValue, candidateTime, activity.getId(),
                    bestValue, bestTime, bestActivity.getId())) {
                bestActivity = activity;
                bestValue = candidateValue;
                bestTime = candidateTime;
            }
        }

        if (bestActivity == null) {
            return null;
        }

        return new PersonalRecordMetric<>(
                bestActivity.getId(),
                bestValue,
                toUserDate(bestTime, zoneId),
                bestTime
        );
    }

    private <T extends Number & Comparable<T>> boolean isBetterCandidate(
            T candidateValue,
            LocalDateTime candidateTime,
            String candidateId,
            T bestValue,
            LocalDateTime bestTime,
            String bestId
    ) {
        int valueCmp = candidateValue.compareTo(bestValue);
        if (valueCmp != 0) {
            return valueCmp > 0;
        }
        int timeCmp = compareTimestamps(candidateTime, bestTime);
        if (timeCmp != 0) {
            return timeCmp > 0;
        }
        if (candidateId == null && bestId == null) {
            return false;
        }
        if (candidateId == null) {
            return false;
        }
        if (bestId == null) {
            return true;
        }
        return candidateId.compareTo(bestId) < 0;
    }

    private int compareTimestamps(LocalDateTime t1, LocalDateTime t2) {
        if (t1 == null && t2 == null) {
            return 0;
        }
        if (t1 == null) {
            return -1;
        }
        if (t2 == null) {
            return 1;
        }
        return t1.compareTo(t2);
    }

    private record ResolvedZone(ZoneId zoneId, String label) {
    }

    private static final class MutableTotals {
        long count;
        int durationMinutes;
        int caloriesBurned;

        void add(int duration, int calories) {
            this.count++;
            this.durationMinutes += duration;
            this.caloriesBurned += calories;
        }
    }
}
