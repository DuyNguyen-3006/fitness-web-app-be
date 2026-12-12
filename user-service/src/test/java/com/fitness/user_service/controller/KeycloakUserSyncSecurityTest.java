package com.fitness.user_service.controller;

import com.fitness.common.api.ApiResponse;
import com.fitness.user_service.application.dto.user.UserResponse;
import com.fitness.user_service.application.services.KeycloakUserSyncService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@SpringBootTest
@AutoConfigureMockMvc
class KeycloakUserSyncSecurityTest {
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private JwtDecoder jwtDecoder;
    @MockitoBean
    private KeycloakUserSyncService syncService;

    @Test
    void syncEndpointRequiresVerifiedJwt() throws Exception {
        mvc.perform(post("/api/users/sync"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void syncUsesClaimsFromVerifiedJwt() throws Exception {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject("keycloak-123")
                .claim("email", "test@example.com")
                .claim("given_name", "Test")
                .claim("family_name", "User")
                .build();
        when(jwtDecoder.decode("test-token")).thenReturn(jwt);
        UserResponse user = new UserResponse();
        user.setKeycloakId("keycloak-123");
        when(syncService.sync("keycloak-123", "test@example.com", "Test", "User"))
                .thenReturn(ApiResponse.success(user));

        mvc.perform(post("/api/users/sync").header("Authorization", "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.keycloakId").value("keycloak-123"));
        verify(syncService).sync("keycloak-123", "test@example.com", "Test", "User");
    }
}
