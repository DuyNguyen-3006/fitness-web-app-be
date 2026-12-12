package com.fitness.user_service.infrastructure.repositories;

import com.fitness.user_service.domain.models.User;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface KeycloakIdentityRepository extends Repository<User, String> {
    boolean existsByKeycloakId(String keycloakId);
    Optional<User> findByKeycloakId(String keycloakId);
    Optional<User> findByEmail(String email);
    User save(User user);
}
