package com.fitness.user_service.controller;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.user.UserResponse;
import com.fitness.user_service.application.services.KeycloakUserSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class KeycloakUserSyncController {
    private final KeycloakUserSyncService syncService;

    @PostMapping("/sync")
    public ResponseEntity<ApiResponse<UserResponse>> syncUser(@AuthenticationPrincipal Jwt jwt) {
        String keycloakId = jwt.getSubject();
        String email = jwt.getClaimAsString("email");

        if (keycloakId == null || keycloakId.isBlank() || email == null || email.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("JWT must contain subject and email claims"));
        }

        return ResponseEntity.ok(syncService.sync(
                keycloakId,
                email,
                jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name")));
    }
}
