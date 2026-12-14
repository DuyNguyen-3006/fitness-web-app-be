package com.fitness.activity_service.infrastructure.config;

import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.WorkoutTemplate;
import com.fitness.activity_service.infrastructure.repositories.WorkoutTemplateRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkoutTemplateSeederTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-06-15T08:00:00Z");

    @Test
    void seedsFourDefaultSystemTemplatesWithExpectedFields() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        when(repository.existsBySystemCode(any())).thenReturn(false);

        WorkoutTemplateSeeder seeder = new WorkoutTemplateSeeder(
                repository,
                Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
        );

        seeder.run(null);

        ArgumentCaptor<WorkoutTemplate> captor = ArgumentCaptor.forClass(WorkoutTemplate.class);
        verify(repository, times(4)).save(captor.capture());

        Map<String, WorkoutTemplate> byCode = captor.getAllValues().stream()
                .collect(Collectors.toMap(WorkoutTemplate::getSystemCode, Function.identity()));

        assertEquals(4, byCode.size());
        LocalDateTime expectedNow = LocalDateTime.of(2026, 6, 15, 8, 0);
        for (WorkoutTemplate template : byCode.values()) {
            assertTrue(template.isSystemTemplate());
            assertNull(template.getUserId());
            assertEquals(expectedNow, template.getCreatedAt());
            assertEquals(expectedNow, template.getUpdatedAt());
        }

        WorkoutTemplate run = byCode.get("SYS_5K_BEGINNER_RUN");
        assertNotNull(run);
        assertEquals("5K Beginner Run", run.getName());
        assertEquals(ActivityType.RUNNING, run.getType());
        assertEquals(35, run.getDefaultDuration());
        assertEquals(350, run.getEstimatedCalories());
        assertEquals(5.0, run.getDefaultMetrics().get("distanceKm"));

        WorkoutTemplate hiit = byCode.get("SYS_30M_HIIT");
        assertNotNull(hiit);
        assertEquals("30m HIIT", hiit.getName());
        assertEquals(ActivityType.HIIT, hiit.getType());
        assertEquals(30, hiit.getDefaultDuration());
        assertEquals(380, hiit.getEstimatedCalories());
        assertEquals(6, hiit.getDefaultMetrics().get("rounds"));

        WorkoutTemplate strength = byCode.get("SYS_UPPER_LOWER_STRENGTH");
        assertNotNull(strength);
        assertEquals("Upper/Lower Strength", strength.getName());
        assertEquals(ActivityType.WEIGHT_LIFTING, strength.getType());
        assertEquals(50, strength.getDefaultDuration());
        assertEquals(320, strength.getEstimatedCalories());
        assertEquals("Upper/Lower", strength.getDefaultMetrics().get("split"));

        WorkoutTemplate yoga = byCode.get("SYS_MORNING_YOGA");
        assertNotNull(yoga);
        assertEquals("Morning Yoga", yoga.getName());
        assertEquals(ActivityType.YOGA, yoga.getType());
        assertEquals(25, yoga.getDefaultDuration());
        assertEquals(110, yoga.getEstimatedCalories());
        assertEquals("Mobility & Breathing", yoga.getDefaultMetrics().get("focus"));
    }

    @Test
    void seederIsIdempotentAndResilientToDuplicateKeyAndOfflineDatabaseErrors() {
        WorkoutTemplateRepository repository = mock(WorkoutTemplateRepository.class);
        when(repository.existsBySystemCode("SYS_5K_BEGINNER_RUN")).thenReturn(true);
        when(repository.existsBySystemCode("SYS_30M_HIIT")).thenReturn(false);
        when(repository.existsBySystemCode("SYS_UPPER_LOWER_STRENGTH")).thenReturn(false);
        when(repository.existsBySystemCode("SYS_MORNING_YOGA")).thenReturn(false);

        when(repository.save(any(WorkoutTemplate.class))).thenAnswer(inv -> {
            WorkoutTemplate t = inv.getArgument(0);
            if ("SYS_30M_HIIT".equals(t.getSystemCode())) {
                throw new DuplicateKeyException("duplicate systemCode");
            }
            return t;
        });

        WorkoutTemplateSeeder seeder = new WorkoutTemplateSeeder(
                repository,
                Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
        );

        assertDoesNotThrow(seeder::seedDefaultTemplates);
        // 1 skipped via existsBySystemCode, 3 save attempts (1 throws DuplicateKeyException, 2 succeed)
        verify(repository, times(3)).save(any(WorkoutTemplate.class));

        // DataAccessException during offline startup must not crash application
        WorkoutTemplateRepository offlineRepository = mock(WorkoutTemplateRepository.class);
        when(offlineRepository.existsBySystemCode(any()))
                .thenThrow(new DataAccessResourceFailureException("MongoDB unavailable"));
        WorkoutTemplateSeeder offlineSeeder = new WorkoutTemplateSeeder(offlineRepository);

        assertDoesNotThrow(() -> offlineSeeder.run(null));
    }

    @Test
    void workoutTemplateDeclaresExpectedMongoCompoundIndexes() {
        CompoundIndexes compoundIndexes = WorkoutTemplate.class.getAnnotation(CompoundIndexes.class);
        assertNotNull(compoundIndexes);

        Map<String, CompoundIndex> byName = Arrays.stream(compoundIndexes.value())
                .collect(Collectors.toMap(CompoundIndex::name, Function.identity()));

        assertEquals(2, byName.size());

        CompoundIndex userSystemIdx = byName.get("idx_template_user_system");
        assertNotNull(userSystemIdx);
        assertEquals("{'userId': 1, 'systemTemplate': 1}", userSystemIdx.def());

        CompoundIndex systemCodeIdx = byName.get("idx_template_system_code");
        assertNotNull(systemCodeIdx);
        assertEquals("{'systemCode': 1}", systemCodeIdx.def());
        assertTrue(systemCodeIdx.unique());
        assertTrue(systemCodeIdx.sparse());
    }
}
