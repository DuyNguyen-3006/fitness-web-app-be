package com.fitness.activity_service.application.services;

import com.fitness.activity_service.application.dto.stats.ActivityStreakResponse;
import com.fitness.activity_service.application.dto.stats.ActivitySummaryResponse;
import com.fitness.activity_service.application.dto.stats.ActivityTimeseriesResponse;
import com.fitness.activity_service.application.dto.stats.HeatmapDay;
import com.fitness.activity_service.application.dto.stats.PersonalRecordResponse;
import com.fitness.activity_service.application.dto.stats.TimeseriesPoint;
import com.fitness.activity_service.domain.models.Activity;
import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.infrastructure.repositories.ActivityRepository;
import com.fitness.common.api.ApiResponse;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActivityStatsServiceTest {

    private static Activity activity(
            String id,
            ActivityType type,
            Integer duration,
            Integer calories,
            LocalDateTime startTime,
            LocalDateTime createdAt,
            Map<String, Object> metrics
    ) {
        return Activity.builder()
                .id(id)
                .userId("user-1")
                .type(type)
                .duration(duration)
                .caloriesBurned(calories)
                .startTime(startTime)
                .createdAt(createdAt)
                .additionalMetrics(metrics)
                .build();
    }

    private static ActivityStatsService createService(ActivityRepository repo, String fixedIsoInstant) {
        return new ActivityStatsService(repo, Clock.fixed(Instant.parse(fixedIsoInstant), ZoneOffset.UTC));
    }

    @Test
    void emptyStatesForAllFourEndpoints() {
        ActivityRepository repo = mock(ActivityRepository.class);
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of());
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        ApiResponse<ActivitySummaryResponse> summaryResp = service.getSummary("user-1", null, null);
        assertTrue(summaryResp.success());
        ActivitySummaryResponse summary = summaryResp.data();
        assertEquals("30d", summary.period());
        assertEquals("UTC", summary.timezone());
        assertEquals(LocalDate.of(2026, 5, 17), summary.fromDate());
        assertEquals(LocalDate.of(2026, 6, 15), summary.toDate());
        assertEquals(0L, summary.totalActivities());
        assertEquals(0, summary.totalDurationMinutes());
        assertEquals(0, summary.totalCaloriesBurned());
        assertEquals(0.0, summary.avgDurationMinutes());
        assertEquals(0.0, summary.avgCaloriesBurned());
        assertEquals(0, summary.activeDays());
        assertNull(summary.favoriteType());
        assertTrue(summary.byType().isEmpty());

        ApiResponse<ActivitySummaryResponse> allSummary = service.getSummary("user-1", "all", "UTC");
        assertNull(allSummary.data().fromDate());
        assertEquals(LocalDate.of(2026, 6, 15), allSummary.data().toDate());

        ApiResponse<ActivityTimeseriesResponse> tsResp = service.getTimeseries("user-1", null, null, null, null);
        assertTrue(tsResp.success());
        assertEquals("daily", tsResp.data().granularity());
        assertEquals(30, tsResp.data().points().size());
        assertTrue(tsResp.data().points().stream().allMatch(p -> p.count() == 0 && p.totalDurationMinutes() == 0));

        ApiResponse<ActivityStreakResponse> streakResp = service.getStreak("user-1", null);
        assertTrue(streakResp.success());
        ActivityStreakResponse streak = streakResp.data();
        assertEquals("UTC", streak.timezone());
        assertEquals(0, streak.currentStreak());
        assertEquals(0, streak.longestStreak());
        assertEquals(0, streak.activeDaysThisWeek());
        assertFalse(streak.activeToday());
        assertNull(streak.lastActiveDate());
        assertEquals(90, streak.heatmap().size());
        assertEquals(LocalDate.of(2026, 3, 18), streak.heatmap().getFirst().date());
        assertEquals(LocalDate.of(2026, 6, 15), streak.heatmap().getLast().date());
        assertTrue(streak.heatmap().stream().allMatch(d -> d.count() == 0 && d.intensityLevel() == 0));

        ApiResponse<List<PersonalRecordResponse>> prResp = service.getPersonalRecords("user-1", null);
        assertTrue(prResp.success());
        assertTrue(prResp.data().isEmpty());
    }

    @Test
    void summaryFiltersAcrossPeriodsRoundsAveragesUsesCreatedAtFallbackAndResolvesFavoriteTieBreakers() {
        ActivityRepository repo = mock(ActivityRepository.class);
        List<Activity> activities = List.of(
                // Inside 7d (2026-06-09 .. 2026-06-15) - null startTime falls back to createdAt
                activity("a1", ActivityType.RUNNING, 30, 200, null, LocalDateTime.of(2026, 6, 15, 8, 0), null),
                activity("a2", ActivityType.CYCLING, 45, 350, LocalDateTime.of(2026, 6, 14, 9, 0), null, null),
                activity("a3", ActivityType.CYCLING, 45, 352, LocalDateTime.of(2026, 6, 14, 18, 0), null, null),
                activity("a4", ActivityType.SWIMMING, 90, 500, LocalDateTime.of(2026, 6, 10, 7, 0), null, null),
                activity("a5", ActivityType.SWIMMING, 0, 100, LocalDateTime.of(2026, 6, 9, 7, 0), null, null),
                // Inside 30d (2026-05-17 .. 2026-06-15), outside 7d
                activity("a6", ActivityType.RUNNING, 35, 250, LocalDateTime.of(2026, 5, 17, 10, 0), null, null),
                // Inside 90d (2026-03-18 .. 2026-06-15), outside 30d
                activity("a7", ActivityType.YOGA, 60, 180, LocalDateTime.of(2026, 3, 18, 10, 0), null, null),
                // Outside 90d (only in all)
                activity("a8", ActivityType.WALKING, 20, 90, LocalDateTime.of(2025, 12, 1, 10, 0), null, null)
        );
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(activities);
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        // 7d: CYCLING (count=2, duration=90) ties with SWIMMING (count=2, duration=90) -> CYCLING wins by name asc
        ActivitySummaryResponse s7 = service.getSummary("user-1", "7D", "UTC").data();
        assertEquals("7d", s7.period());
        assertEquals(LocalDate.of(2026, 6, 9), s7.fromDate());
        assertEquals(LocalDate.of(2026, 6, 15), s7.toDate());
        assertEquals(5L, s7.totalActivities());
        assertEquals(210, s7.totalDurationMinutes());
        assertEquals(1502, s7.totalCaloriesBurned());
        assertEquals(42.0, s7.avgDurationMinutes());
        assertEquals(300.4, s7.avgCaloriesBurned());
        assertEquals(4, s7.activeDays());
        assertEquals(ActivityType.CYCLING, s7.favoriteType());
        assertEquals(List.of(ActivityType.RUNNING, ActivityType.CYCLING, ActivityType.SWIMMING),
                List.copyOf(s7.byType().keySet()));

        // 30d: adds a6 (RUNNING 35m) -> RUNNING count=2 (65m), CYCLING count=2 (90m), SWIMMING count=2 (90m)
        ActivitySummaryResponse s30 = service.getSummary("user-1", "30d", "UTC").data();
        assertEquals(6L, s30.totalActivities());
        assertEquals(245, s30.totalDurationMinutes());
        // 245 / 6 = 40.8333... -> 40.83
        assertEquals(40.83, s30.avgDurationMinutes());
        // 1752 / 6 = 292.0
        assertEquals(292.0, s30.avgCaloriesBurned());
        assertEquals(5, s30.activeDays());

        // 90d: adds a7 (YOGA)
        ActivitySummaryResponse s90 = service.getSummary("user-1", "90d", "UTC").data();
        assertEquals(7L, s90.totalActivities());
        assertEquals(LocalDate.of(2026, 3, 18), s90.fromDate());

        // all: includes a8
        ActivitySummaryResponse sAll = service.getSummary("user-1", "all", "UTC").data();
        assertEquals(8L, sAll.totalActivities());
        assertEquals(LocalDate.of(2025, 12, 1), sAll.fromDate());
        assertEquals(LocalDate.of(2026, 6, 15), sAll.toDate());
    }

    @Test
    void summaryFavoriteTypeTieBreakerPrefersHigherDurationBeforeName() {
        ActivityRepository repo = mock(ActivityRepository.class);
        List<Activity> activities = List.of(
                activity("a1", ActivityType.CYCLING, 20, 150, LocalDateTime.of(2026, 6, 14, 10, 0), null, null),
                activity("a2", ActivityType.RUNNING, 45, 400, LocalDateTime.of(2026, 6, 15, 10, 0), null, null)
        );
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(activities);
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        ActivitySummaryResponse summary = service.getSummary("user-1", "7d", "UTC").data();
        assertEquals(ActivityType.RUNNING, summary.favoriteType());
    }

    @Test
    void summaryValidatesPeriodTimezoneAndUserId() {
        ActivityRepository repo = mock(ActivityRepository.class);
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of());
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        assertThrows(IllegalArgumentException.class, () -> service.getSummary(" ", "7d", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getSummary(null, "7d", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getSummary("user-1", "14d", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getSummary("user-1", "7d", "Mars/Phobos"));
    }

    @Test
    void timezoneBoundariesShiftSummaryTimeseriesStreakAndPersonalRecordsDates() {
        ActivityRepository repo = mock(ActivityRepository.class);
        // 2026-01-15T02:00Z -> 2026-01-14T21:00 EST (America/New_York)
        Activity earlyMorningUtc = activity(
                "early", ActivityType.RUNNING, 40, 350,
                LocalDateTime.of(2026, 1, 15, 2, 0), null, Map.of("distanceKm", 8.0)
        );
        // 2026-01-15T20:00Z -> 2026-01-16T03:00+07 (Asia/Ho_Chi_Minh)
        Activity lateEveningUtc = activity(
                "late", ActivityType.CYCLING, 60, 500,
                LocalDateTime.of(2026, 1, 15, 20, 0), null, Map.of("distanceKm", 20.0)
        );
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(lateEveningUtc, earlyMorningUtc));

        // Clock is 2026-01-15T22:00:00Z:
        // - UTC today = 2026-01-15
        // - Asia/Ho_Chi_Minh today = 2026-01-16
        // - America/New_York today = 2026-01-15 (17:00 EST)
        ActivityStatsService service = createService(repo, "2026-01-15T22:00:00Z");

        // Summary: in UTC both fall on 2026-01-15 (1 active day); in HCM they fall on 2026-01-15 & 2026-01-16 (2 active days)
        assertEquals(1, service.getSummary("user-1", "7d", "UTC").data().activeDays());
        assertEquals(2, service.getSummary("user-1", "7d", "Asia/Ho_Chi_Minh").data().activeDays());
        assertEquals(2, service.getSummary("user-1", "7d", "America/New_York").data().activeDays());

        // Timeseries on 2026-01-14 .. 2026-01-16
        LocalDate from = LocalDate.of(2026, 1, 14);
        LocalDate to = LocalDate.of(2026, 1, 16);
        List<TimeseriesPoint> utcPts = service.getTimeseries("user-1", "daily", from, to, "UTC").data().points();
        assertEquals(0L, utcPts.get(0).count());
        assertEquals(2L, utcPts.get(1).count());
        assertEquals(0L, utcPts.get(2).count());

        List<TimeseriesPoint> nyPts = service.getTimeseries("user-1", "daily", from, to, "America/New_York").data().points();
        assertEquals(1L, nyPts.get(0).count()); // 2026-01-14
        assertEquals(1L, nyPts.get(1).count()); // 2026-01-15
        assertEquals(0L, nyPts.get(2).count());

        List<TimeseriesPoint> hcmPts = service.getTimeseries("user-1", "daily", from, to, "Asia/Ho_Chi_Minh").data().points();
        assertEquals(0L, hcmPts.get(0).count());
        assertEquals(1L, hcmPts.get(1).count()); // 2026-01-15
        assertEquals(1L, hcmPts.get(2).count()); // 2026-01-16

        // Streak: in HCM both 2026-01-15 and 2026-01-16 are active -> streak 2, activeToday true
        ActivityStreakResponse hcmStreak = service.getStreak("user-1", "Asia/Ho_Chi_Minh").data();
        assertTrue(hcmStreak.activeToday());
        assertEquals(2, hcmStreak.currentStreak());
        assertEquals(LocalDate.of(2026, 1, 16), hcmStreak.lastActiveDate());

        // Personal records achievedDate shifts with timezone
        List<PersonalRecordResponse> nyPrs = service.getPersonalRecords("user-1", "America/New_York").data();
        assertEquals(LocalDate.of(2026, 1, 14), nyPrs.get(0).longestDuration().achievedDate());
        List<PersonalRecordResponse> hcmPrs = service.getPersonalRecords("user-1", "Asia/Ho_Chi_Minh").data();
        assertEquals(LocalDate.of(2026, 1, 16), hcmPrs.get(1).longestDuration().achievedDate());
    }

    @Test
    void weekMonthLeapYearAndYearRolloversAreHandledAccurately() {
        ActivityRepository repo = mock(ActivityRepository.class);

        // 1. Week rollover: Mon 2026-06-08, Wed 2026-06-10, Sun 2026-06-14
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("w3", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 6, 14, 9, 0), null, null),
                activity("w2", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 6, 10, 9, 0), null, null),
                activity("w1", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 6, 8, 9, 0), null, null)
        ));
        ActivityStatsService sundayService = createService(repo, "2026-06-14T18:00:00Z");
        assertEquals(3, sundayService.getStreak("user-1", "UTC").data().activeDaysThisWeek());

        ActivityStatsService mondayService = createService(repo, "2026-06-15T08:00:00Z");
        ActivityStreakResponse mondayStreak = mondayService.getStreak("user-1", "UTC").data();
        assertEquals(0, mondayStreak.activeDaysThisWeek());
        assertFalse(mondayStreak.activeToday());
        assertEquals(1, mondayStreak.currentStreak());

        // 2. Month rollover: Jan 30 -> Jan 31 -> Feb 1
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("m3", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 2, 1, 9, 0), null, null),
                activity("m2", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 1, 31, 9, 0), null, null),
                activity("m1", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 1, 30, 9, 0), null, null)
        ));
        ActivityStreakResponse monthStreak = createService(repo, "2026-02-01T12:00:00Z").getStreak("user-1", "UTC").data();
        assertEquals(3, monthStreak.currentStreak());
        assertEquals(3, monthStreak.longestStreak());

        // 3. Leap-year rollover: 2024-02-28 -> 2024-02-29 -> 2024-03-01
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("l3", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2024, 3, 1, 9, 0), null, null),
                activity("l2", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2024, 2, 29, 9, 0), null, null),
                activity("l1", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2024, 2, 28, 9, 0), null, null)
        ));
        ActivityStatsService leapService = createService(repo, "2024-03-01T12:00:00Z");
        ActivityStreakResponse leapStreak = leapService.getStreak("user-1", "UTC").data();
        assertEquals(3, leapStreak.currentStreak());
        assertEquals(3, leapStreak.longestStreak());
        List<TimeseriesPoint> leapPoints = leapService.getTimeseries(
                "user-1", "daily", LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 1), "UTC"
        ).data().points();
        assertEquals(List.of("2024-02-28", "2024-02-29", "2024-03-01"),
                leapPoints.stream().map(TimeseriesPoint::label).toList());

        // 4. Year rollover: 2025-12-29 -> 2026-01-04 (ISO week 2026-W01) + streak across Dec 31 -> Jan 1
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("y2", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 1, 1, 9, 0), null, null),
                activity("y1", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2025, 12, 31, 9, 0), null, null)
        ));
        ActivityStatsService newYearService = createService(repo, "2026-01-01T12:00:00Z");
        assertEquals(2, newYearService.getStreak("user-1", "UTC").data().currentStreak());

        ActivityTimeseriesResponse weeklyNewYear = newYearService.getTimeseries(
                "user-1", "weekly", LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 4), "UTC"
        ).data();
        assertEquals(1, weeklyNewYear.points().size());
        TimeseriesPoint point = weeklyNewYear.points().getFirst();
        assertEquals("2026-W01", point.label());
        assertEquals(LocalDate.of(2025, 12, 29), point.bucketStart());
        assertEquals(LocalDate.of(2026, 1, 4), point.bucketEnd());
        assertEquals(2L, point.count());
    }

    @Test
    void streakHandlesYesterdayActiveBrokenStreakAndHeatmapIntensityLevels() {
        ActivityRepository repo = mock(ActivityRepository.class);
        // Active yesterday (2026-06-14) and day before (2026-06-13) -> activeToday=false, currentStreak=2
        // Earlier 4-day streak (2026-05-01..2026-05-04) with durations hitting levels 1,2,3,4
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("s1", ActivityType.RUNNING, 25, 150, LocalDateTime.of(2026, 6, 14, 10, 0), null, null), // <30 -> level 1
                activity("s2", ActivityType.RUNNING, 30, 200, LocalDateTime.of(2026, 6, 13, 10, 0), null, null), // 30..59 -> level 2
                activity("p4", ActivityType.CYCLING, 60, 400, LocalDateTime.of(2026, 5, 4, 10, 0), null, null),   // 60..89 -> level 3
                activity("p3", ActivityType.CYCLING, 90, 600, LocalDateTime.of(2026, 5, 3, 10, 0), null, null),   // >=90 -> level 4
                activity("p2", ActivityType.CYCLING, 45, 300, LocalDateTime.of(2026, 5, 2, 10, 0), null, null),
                activity("p1", ActivityType.CYCLING, 15, 100, LocalDateTime.of(2026, 5, 1, 10, 0), null, null)
        ));
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        ActivityStreakResponse streak = service.getStreak("user-1", "UTC").data();
        assertFalse(streak.activeToday());
        assertEquals(2, streak.currentStreak());
        assertEquals(4, streak.longestStreak());
        assertEquals(LocalDate.of(2026, 6, 14), streak.lastActiveDate());
        assertEquals(90, streak.heatmap().size());

        Map<LocalDate, HeatmapDay> byDate = streak.heatmap().stream()
                .collect(java.util.stream.Collectors.toMap(HeatmapDay::date, d -> d));
        assertEquals(0, byDate.get(LocalDate.of(2026, 6, 15)).intensityLevel());
        assertEquals(1, byDate.get(LocalDate.of(2026, 6, 14)).intensityLevel());
        assertEquals(2, byDate.get(LocalDate.of(2026, 6, 13)).intensityLevel());
        assertEquals(3, byDate.get(LocalDate.of(2026, 5, 4)).intensityLevel());
        assertEquals(4, byDate.get(LocalDate.of(2026, 5, 3)).intensityLevel());

        // Broken streak: clock moves to 2026-06-16 (neither today nor yesterday active)
        ActivityStatsService brokenService = createService(repo, "2026-06-16T12:00:00Z");
        ActivityStreakResponse broken = brokenService.getStreak("user-1", "UTC").data();
        assertFalse(broken.activeToday());
        assertEquals(0, broken.currentStreak());
        assertEquals(4, broken.longestStreak());
    }

    @Test
    void timeseriesValidationAndZeroFilledGaps() {
        ActivityRepository repo = mock(ActivityRepository.class);
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("t1", ActivityType.RUNNING, 40, 300, LocalDateTime.of(2026, 6, 1, 9, 0), null, null),
                activity("t2", ActivityType.RUNNING, 20, 150, LocalDateTime.of(2026, 6, 3, 9, 0), null, null)
        ));
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        ActivityTimeseriesResponse resp = service.getTimeseries(
                "user-1", "daily", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 4), "UTC"
        ).data();
        assertEquals(4, resp.points().size());
        assertEquals(1L, resp.points().get(0).count());
        assertEquals(0L, resp.points().get(1).count());
        assertEquals(1L, resp.points().get(2).count());
        assertEquals(0L, resp.points().get(3).count());

        assertThrows(IllegalArgumentException.class, () -> service.getTimeseries(
                "user-1", "daily", LocalDate.of(2026, 6, 5), LocalDate.of(2026, 6, 4), "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getTimeseries(
                "user-1", "monthly", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 4), "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getTimeseries(
                "user-1", "daily", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 3), "UTC"));
        assertThrows(IllegalArgumentException.class, () -> service.getTimeseries(
                "user-1", "weekly", LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1), "UTC"));
    }

    @Test
    void personalRecordsHandleDistanceKeysTieBreakerAndAbsentDistance() {
        ActivityRepository repo = mock(ActivityRepository.class);
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                // RUNNING: tie on duration (60) and distance (10.5) -> more recent r2 wins; r1 has higher calories
                activity("r1", ActivityType.RUNNING, 60, 700, LocalDateTime.of(2026, 6, 10, 7, 0), null,
                        Map.of("distanceKm", 10.5)),
                activity("r2", ActivityType.RUNNING, 60, 620, LocalDateTime.of(2026, 6, 14, 7, 0), null,
                        Map.of("distance", "10.5")),
                // YOGA: no distance metrics, invalid negative/zero ignored
                activity("y1", ActivityType.YOGA, 50, 200, LocalDateTime.of(2026, 6, 12, 8, 0), null,
                        Map.of("distanceKm", 0, "notes", "stretch"))
        ));
        ActivityStatsService service = createService(repo, "2026-06-15T12:00:00Z");

        List<PersonalRecordResponse> records = service.getPersonalRecords("user-1", "UTC").data();
        assertEquals(2, records.size());

        PersonalRecordResponse running = records.get(0);
        assertEquals(ActivityType.RUNNING, running.type());
        assertEquals(2L, running.totalSessions());
        assertEquals("r2", running.longestDuration().activityId());
        assertEquals(60, running.longestDuration().value());
        assertEquals("r1", running.highestCalories().activityId());
        assertEquals(700, running.highestCalories().value());
        assertNotNull(running.highestDistanceKm());
        assertEquals("r2", running.highestDistanceKm().activityId());
        assertEquals(10.5, running.highestDistanceKm().value());

        PersonalRecordResponse yoga = records.get(1);
        assertEquals(ActivityType.YOGA, yoga.type());
        assertEquals(1L, yoga.totalSessions());
        assertEquals("y1", yoga.longestDuration().activityId());
        assertNull(yoga.highestDistanceKm());
    }

    @Test
    void dstBoundaryMultipleSameDayActivitiesAndIsoWeek53Rollover() {
        ActivityRepository repo = mock(ActivityRepository.class);
        // Spring-forward DST in America/New_York happens on 2026-03-08 (EST -05:00 -> EDT -04:00)
        // 2026-03-09T03:30:00Z is 2026-03-08 23:30 EDT (still Mar 8 in NY, Mar 9 in UTC)
        // Two sessions on the same NY local day (2026-03-08): 25m + 40m = 65m -> intensityLevel 3, streak day counted once
        when(repo.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("dst-1", ActivityType.RUNNING, 25, 200, LocalDateTime.of(2026, 3, 8, 15, 0), null, null),
                activity("dst-2", ActivityType.WALKING, 40, 220, LocalDateTime.of(2026, 3, 9, 3, 30), null, null)
        ));
        ActivityStatsService dstService = createService(repo, "2026-03-09T12:00:00Z");

        ActivityStreakResponse nyStreak = dstService.getStreak("user-1", "America/New_York").data();
        assertFalse(nyStreak.activeToday()); // active on Mar 8, today is Mar 9
        assertEquals(1, nyStreak.currentStreak());
        assertEquals(1, nyStreak.longestStreak());
        assertEquals(0, nyStreak.activeDaysThisWeek()); // Monday Mar 9 reset
        HeatmapDay mar8 = nyStreak.heatmap().stream()
                .filter(d -> d.date().equals(LocalDate.of(2026, 3, 8)))
                .findFirst().orElseThrow();
        assertEquals(2, mar8.count());
        assertEquals(65, mar8.totalDurationMinutes());
        assertEquals(420, mar8.totalCaloriesBurned());
        assertEquals(3, mar8.intensityLevel());

        // 53-week ISO year rollover: 2020-W53 (Dec 28..Jan 3) -> 2021-W01 (Jan 4..Jan 10)
        ActivityRepository repo53 = mock(ActivityRepository.class);
        when(repo53.findByUserIdOrderByStartTimeDesc("user-1")).thenReturn(List.of(
                activity("w53", ActivityType.CYCLING, 30, 300, LocalDateTime.of(2021, 1, 2, 10, 0), null, null),
                activity("w01", ActivityType.CYCLING, 45, 450, LocalDateTime.of(2021, 1, 5, 10, 0), null, null)
        ));
        ActivityStatsService service53 = createService(repo53, "2021-01-10T12:00:00Z");
        ActivityTimeseriesResponse weekly53 = service53.getTimeseries(
                "user-1", "weekly", LocalDate.of(2020, 12, 28), LocalDate.of(2021, 1, 10), "UTC"
        ).data();
        assertEquals(2, weekly53.points().size());
        assertEquals("2020-W53", weekly53.points().get(0).label());
        assertEquals(1L, weekly53.points().get(0).count());
        assertEquals("2021-W01", weekly53.points().get(1).label());
        assertEquals(1L, weekly53.points().get(1).count());
    }

    @Test
    void validationRunsBeforeRepositoryAndHandlesCorruptedEdgeFields() {
        ActivityRepository invalidRepo = mock(ActivityRepository.class);
        ActivityStatsService invalidService = createService(invalidRepo, "2026-06-15T12:00:00Z");

        assertThrows(IllegalArgumentException.class, () -> invalidService.getSummary("user-1", "bad", "UTC"));
        assertThrows(IllegalArgumentException.class, () -> invalidService.getTimeseries(
                "user-1", "daily", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2), "UTC")); // 367 inclusive days
        assertThrows(IllegalArgumentException.class, () -> invalidService.getStreak("user-1", "Invalid/Zone"));
        assertThrows(IllegalArgumentException.class, () -> invalidService.getPersonalRecords("   ", "UTC"));
        org.mockito.Mockito.verifyNoInteractions(invalidRepo);

        // Null list return, corrupted fields (null duration/type/timestamps, negative duration, NaN/Infinity distance, future date in 'all')
        ActivityRepository edgeRepo = mock(ActivityRepository.class);
        when(edgeRepo.findByUserIdOrderByStartTimeDesc("null-user")).thenReturn(null);
        List<Activity> edgeList = new java.util.ArrayList<>();
        edgeList.add(null);
        edgeList.add(activity("e1", ActivityType.RUNNING, -10, null, LocalDateTime.of(2026, 6, 20, 10, 0), null,
                Map.of("distanceKm", "NaN")));
        edgeList.add(activity("e2", null, null, 100, null, null, Map.of("distanceKm", "Infinity")));
        when(edgeRepo.findByUserIdOrderByStartTimeDesc("edge-user")).thenReturn(edgeList);

        ActivityStatsService edgeService = createService(edgeRepo, "2026-06-15T12:00:00Z");
        assertEquals(0L, edgeService.getSummary("null-user", "30d", "UTC").data().totalActivities());

        ActivitySummaryResponse allSummary = edgeService.getSummary("edge-user", "all", "UTC").data();
        assertEquals(2L, allSummary.totalActivities());
        assertEquals(0, allSummary.totalDurationMinutes()); // negative clamped to 0
        assertEquals(100, allSummary.totalCaloriesBurned());
        assertEquals(LocalDate.of(2026, 6, 20), allSummary.fromDate());
        assertEquals(LocalDate.of(2026, 6, 20), allSummary.toDate()); // never fromDate > toDate

        List<PersonalRecordResponse> prs = edgeService.getPersonalRecords("edge-user", "UTC").data();
        assertEquals(1, prs.size());
        assertNull(prs.get(0).longestDuration());
        assertNull(prs.get(0).highestDistanceKm());
    }
}
