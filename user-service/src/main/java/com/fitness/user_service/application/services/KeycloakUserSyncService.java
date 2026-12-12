package com.fitness.user_service.application.services;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.user.UserResponse;
import com.fitness.user_service.application.exceptions.UserAlreadyExistsException;
import com.fitness.user_service.application.mapper.UserMapper;
import com.fitness.user_service.domain.models.User;
import com.fitness.user_service.infrastructure.repositories.KeycloakIdentityRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KeycloakUserSyncService {
    private final KeycloakIdentityRepository repository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public ApiResponse<UserResponse> sync(
            String keycloakId,
            String email,
            String firstName,
            String lastName) {
        User user = repository.findByKeycloakId(keycloakId)
                .orElseGet(() -> linkExistingUserOrCreate(keycloakId, email, firstName, lastName));

        return ApiResponse.success("Keycloak user synchronized successfully", userMapper.toResponse(user));
    }

    private User linkExistingUserOrCreate(
            String keycloakId,
            String email,
            String firstName,
            String lastName) {
        return repository.findByEmail(email)
                .map(existing -> linkExistingUser(existing, keycloakId))
                .orElseGet(() -> createUser(keycloakId, email, firstName, lastName));
    }

    private User linkExistingUser(User user, String keycloakId) {
        String existingKeycloakId = user.getKeycloakId();
        if (existingKeycloakId != null
                && !existingKeycloakId.isBlank()
                && !existingKeycloakId.equals(keycloakId)) {
            throw new UserAlreadyExistsException();
        }

        if (keycloakId.equals(existingKeycloakId)) {
            return user;
        }

        user.setKeycloakId(keycloakId);
        user.setUpdatedAt(LocalDateTime.now());
        return repository.save(user);
    }

    private User createUser(
            String keycloakId,
            String email,
            String firstName,
            String lastName) {
        LocalDateTime now = LocalDateTime.now();
        User user = new User();
        user.setKeycloakId(keycloakId);
        user.setEmail(email);
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        return repository.save(user);
    }
}
