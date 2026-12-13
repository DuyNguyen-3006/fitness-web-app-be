package com.fitness.user_service.infrastructure.repositories;

import com.fitness.user_service.domain.models.BodyMetricLog;
import com.fitness.user_service.domain.models.FitnessLevel;
import com.fitness.user_service.domain.models.FitnessProfile;
import com.fitness.user_service.domain.models.Gender;
import com.fitness.user_service.domain.models.PrimaryGoal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class FitnessProfileRepositoryTest {

    @Autowired
    private FitnessProfileRepository fitnessProfileRepository;

    @Autowired
    private BodyMetricLogRepository bodyMetricLogRepository;

    @BeforeEach
    void cleanUp() {
        bodyMetricLogRepository.deleteAll();
        fitnessProfileRepository.deleteAll();
    }

    @Test
    void fitnessProfilePersistsAndEnforcesUniqueUserId() {
        FitnessProfile first = new FitnessProfile();
        first.setUserId("user-1");
        first.setHeightCm(175.0);
        first.setWeightKg(70.0);
        first.setTargetWeightKg(68.0);
        first.setDateOfBirth(LocalDate.of(1996, 6, 15));
        first.setGender(Gender.MALE);
        first.setFitnessLevel(FitnessLevel.MODERATE);
        first.setPrimaryGoal(PrimaryGoal.LOSE_WEIGHT);
        first.setWeeklyAvailabilityDays(4);
        first.setCreatedAt(LocalDateTime.of(2026, 6, 15, 10, 0));
        first.setUpdatedAt(LocalDateTime.of(2026, 6, 15, 10, 0));

        FitnessProfile saved = fitnessProfileRepository.saveAndFlush(first);
        assertNotNull(saved.getId());
        assertTrue(fitnessProfileRepository.findByUserId("user-1").isPresent());

        FitnessProfile duplicate = new FitnessProfile();
        duplicate.setUserId("user-1");
        duplicate.setHeightCm(180.0);
        duplicate.setWeightKg(75.0);
        duplicate.setDateOfBirth(LocalDate.of(1995, 1, 1));
        duplicate.setGender(Gender.MALE);
        duplicate.setFitnessLevel(FitnessLevel.ACTIVE);
        duplicate.setPrimaryGoal(PrimaryGoal.MAINTAIN);
        duplicate.setWeeklyAvailabilityDays(5);

        assertThrows(DataIntegrityViolationException.class, () -> fitnessProfileRepository.saveAndFlush(duplicate));
    }

    @Test
    void bodyMetricLogsQueryByUserAndDateRangesOrderedDesc() {
        BodyMetricLog older = bodyMetricLog("user-1", 74.0, LocalDate.of(2026, 6, 1), LocalDateTime.of(2026, 6, 1, 8, 0));
        BodyMetricLog sameDayMorning = bodyMetricLog("user-1", 72.5, LocalDate.of(2026, 6, 10), LocalDateTime.of(2026, 6, 10, 7, 0));
        BodyMetricLog sameDayEvening = bodyMetricLog("user-1", 72.0, LocalDate.of(2026, 6, 10), LocalDateTime.of(2026, 6, 10, 20, 0));
        BodyMetricLog latest = bodyMetricLog("user-1", 71.0, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 9, 0));
        BodyMetricLog otherUser = bodyMetricLog("user-2", 85.0, LocalDate.of(2026, 6, 12), LocalDateTime.of(2026, 6, 12, 9, 0));

        bodyMetricLogRepository.saveAllAndFlush(List.of(older, sameDayMorning, sameDayEvening, latest, otherUser));

        List<BodyMetricLog> allForUser1 =
                bodyMetricLogRepository.findByUserIdOrderByRecordedDateDescCreatedAtDesc("user-1");
        assertEquals(List.of(71.0, 72.0, 72.5, 74.0), allForUser1.stream().map(BodyMetricLog::getWeightKg).toList());

        List<BodyMetricLog> between =
                bodyMetricLogRepository.findByUserIdAndRecordedDateBetweenOrderByRecordedDateDescCreatedAtDesc(
                        "user-1", LocalDate.of(2026, 6, 5), LocalDate.of(2026, 6, 10));
        assertEquals(List.of(72.0, 72.5), between.stream().map(BodyMetricLog::getWeightKg).toList());

        List<BodyMetricLog> fromOnly =
                bodyMetricLogRepository.findByUserIdAndRecordedDateGreaterThanEqualOrderByRecordedDateDescCreatedAtDesc(
                        "user-1", LocalDate.of(2026, 6, 10));
        assertEquals(List.of(71.0, 72.0, 72.5), fromOnly.stream().map(BodyMetricLog::getWeightKg).toList());

        List<BodyMetricLog> toOnly =
                bodyMetricLogRepository.findByUserIdAndRecordedDateLessThanEqualOrderByRecordedDateDescCreatedAtDesc(
                        "user-1", LocalDate.of(2026, 6, 10));
        assertEquals(List.of(72.0, 72.5, 74.0), toOnly.stream().map(BodyMetricLog::getWeightKg).toList());
    }

    private static BodyMetricLog bodyMetricLog(
            String userId,
            double weightKg,
            LocalDate recordedDate,
            LocalDateTime createdAt
    ) {
        BodyMetricLog log = new BodyMetricLog();
        log.setUserId(userId);
        log.setWeightKg(weightKg);
        log.setRecordedDate(recordedDate);
        log.setCreatedAt(createdAt);
        return log;
    }
}
