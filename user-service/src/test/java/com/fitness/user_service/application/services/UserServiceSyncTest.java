package com.fitness.user_service.application.services;

import com.fitness.user_service.application.exceptions.UserAlreadyExistsException;
import com.fitness.user_service.application.mapper.UserMapper;
import com.fitness.user_service.domain.models.User;
import com.fitness.user_service.infrastructure.config.PasswordConfig;
import com.fitness.user_service.infrastructure.repositories.KeycloakIdentityRepository;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserServiceSyncTest {
    private final KeycloakIdentityRepository repository = mock(KeycloakIdentityRepository.class);
    private final PasswordEncoder encoder = new PasswordConfig().passwordEncoder();
    private final KeycloakUserSyncService service = new KeycloakUserSyncService(repository, Mappers.getMapper(UserMapper.class), encoder);

    @Test
    void createsKeycloakUserWithUnusableLocalPassword() {
        when(repository.findByKeycloakId("keycloak-123")).thenReturn(Optional.empty());
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.sync("keycloak-123", "test@example.com", "Test", "User");

        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(repository).save(captor.capture());
        User saved = captor.getValue();
        assertEquals("keycloak-123", saved.getKeycloakId());
        assertEquals("test@example.com", saved.getEmail());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
        assertNotNull(saved.getPassword());
        assertTrue(result.success());
        assertEquals("keycloak-123", result.data().getKeycloakId());
    }

    @Test
    void repeatedSyncReturnsExistingUserWithoutSavingAgain() {
        User existing = new User();
        existing.setId("local-123");
        existing.setKeycloakId("keycloak-123");
        existing.setEmail("test@example.com");
        when(repository.findByKeycloakId("keycloak-123")).thenReturn(Optional.of(existing));

        var result = service.sync("keycloak-123", "test@example.com", "Test", "User");

        assertEquals("local-123", result.data().getId());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void linksExistingEmailWhenKeycloakIdIsMissing() {
        when(repository.findByKeycloakId("keycloak-123")).thenReturn(Optional.empty());
        User existing = new User();
        existing.setId("local-123");
        existing.setEmail("test@example.com");
        when(repository.findByEmail("test@example.com")).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        var result = service.sync("keycloak-123", "test@example.com", "Test", "User");

        assertEquals("keycloak-123", existing.getKeycloakId());
        assertNotNull(existing.getUpdatedAt());
        assertEquals("local-123", result.data().getId());
        verify(repository).save(existing);
    }

    @Test
    void rejectsEmailAlreadyLinkedToDifferentKeycloakAccount() {
        when(repository.findByKeycloakId("keycloak-123")).thenReturn(Optional.empty());
        User existing = new User();
        existing.setEmail("test@example.com");
        existing.setKeycloakId("another-keycloak-user");
        when(repository.findByEmail("test@example.com")).thenReturn(Optional.of(existing));

        assertThrows(UserAlreadyExistsException.class,
                () -> service.sync("keycloak-123", "test@example.com", "Test", "User"));
        verify(repository, never()).save(any(User.class));
    }
}
