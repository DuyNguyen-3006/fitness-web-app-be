package com.fitness.activity_service.infrastructure.config;

import com.fitness.activity_service.domain.models.ActivityType;
import com.fitness.activity_service.domain.models.WorkoutTemplate;
import com.fitness.activity_service.infrastructure.repositories.WorkoutTemplateRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
@ConditionalOnProperty(name = "fitness.templates.seed.enabled", havingValue = "true", matchIfMissing = true)
public class WorkoutTemplateSeeder implements ApplicationRunner {

    private final WorkoutTemplateRepository repository;
    private final Clock clock;

    @Autowired
    public WorkoutTemplateSeeder(WorkoutTemplateRepository repository) {
        this(repository, Clock.systemUTC());
    }

    public WorkoutTemplateSeeder(WorkoutTemplateRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedDefaultTemplates();
    }

    public void seedDefaultTemplates() {
        try {
            LocalDateTime now = LocalDateTime.now(clock);
            for (WorkoutTemplate template : defaultTemplates(now)) {
                if (repository.existsBySystemCode(template.getSystemCode())) {
                    continue;
                }
                try {
                    repository.save(template);
                } catch (DuplicateKeyException ex) {
                    log.debug("System workout template {} already exists, skipping", template.getSystemCode());
                }
            }
        } catch (DataAccessException ex) {
            log.warn("Could not seed default workout templates: {}", ex.getMessage());
        }
    }

    private List<WorkoutTemplate> defaultTemplates(LocalDateTime now) {
        return List.of(
                WorkoutTemplate.builder()
                        .userId(null)
                        .systemCode("SYS_5K_BEGINNER_RUN")
                        .systemTemplate(true)
                        .name("5K Beginner Run")
                        .description("A steady-paced 5K run designed for beginners building aerobic endurance.")
                        .type(ActivityType.RUNNING)
                        .defaultDuration(35)
                        .estimatedCalories(350)
                        .defaultMetrics(Map.of("distanceKm", 5.0, "difficulty", "BEGINNER", "paceTarget", "7:00/km"))
                        .createdAt(now)
                        .updatedAt(now)
                        .build(),
                WorkoutTemplate.builder()
                        .userId(null)
                        .systemCode("SYS_30M_HIIT")
                        .systemTemplate(true)
                        .name("30m HIIT")
                        .description("High-intensity interval session alternating 40s work and 20s rest across 6 rounds.")
                        .type(ActivityType.HIIT)
                        .defaultDuration(30)
                        .estimatedCalories(380)
                        .defaultMetrics(Map.of("rounds", 6, "workSeconds", 40, "restSeconds", 20, "difficulty", "INTERMEDIATE"))
                        .createdAt(now)
                        .updatedAt(now)
                        .build(),
                WorkoutTemplate.builder()
                        .userId(null)
                        .systemCode("SYS_UPPER_LOWER_STRENGTH")
                        .systemTemplate(true)
                        .name("Upper/Lower Strength")
                        .description("Balanced compound strength workout targeting major upper and lower body muscle groups.")
                        .type(ActivityType.WEIGHT_LIFTING)
                        .defaultDuration(50)
                        .estimatedCalories(320)
                        .defaultMetrics(Map.of("split", "Upper/Lower", "sets", 4, "reps", "8-12", "difficulty", "INTERMEDIATE"))
                        .createdAt(now)
                        .updatedAt(now)
                        .build(),
                WorkoutTemplate.builder()
                        .userId(null)
                        .systemCode("SYS_MORNING_YOGA")
                        .systemTemplate(true)
                        .name("Morning Yoga")
                        .description("Gentle full-body flow focused on mobility, posture, and mindful breathing.")
                        .type(ActivityType.YOGA)
                        .defaultDuration(25)
                        .estimatedCalories(110)
                        .defaultMetrics(Map.of("focus", "Mobility & Breathing", "difficulty", "BEGINNER"))
                        .createdAt(now)
                        .updatedAt(now)
                        .build()
        );
    }
}
