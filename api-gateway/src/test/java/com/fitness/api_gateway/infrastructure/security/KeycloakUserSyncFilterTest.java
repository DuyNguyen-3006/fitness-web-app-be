package com.fitness.api_gateway.infrastructure.security;

import com.fitness.api_gateway.application.services.UserService;
import com.fitness.api_gateway.application.services.dto.UserResponse;
import com.fitness.common.api.ApiResponse;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KeycloakUserSyncFilterTest {
    private final UserService userService = mock(UserService.class);
    private final KeycloakUserSyncFilter filter = new KeycloakUserSyncFilter(userService);

    @Test
    void synchronizesUnknownKeycloakUserAndForwardsIdentityHeader() throws Exception {
        String bearerToken = "Bearer " + token("keycloak-123", "test@example.com");
        when(userService.validateUser("keycloak-123", bearerToken))
                .thenReturn(Mono.just(ApiResponse.success(false)));
        UserResponse synchronizedUser = new UserResponse();
        synchronizedUser.setKeycloakId("keycloak-123");
        when(userService.syncUser(bearerToken))
                .thenReturn(Mono.just(ApiResponse.success(synchronizedUser)));

        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        WebFilterChain chain = exchange -> {
            forwarded.set(exchange);
            return Mono.empty();
        };
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/activities")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken));

        filter.filter(exchange, chain).block();

        assertNotNull(forwarded.get());
        assertEquals("keycloak-123",
                forwarded.get().getRequest().getHeaders().getFirst("X-User-Id"));
        verify(userService).syncUser(bearerToken);
    }

    @Test
    void doesNotSynchronizeExistingKeycloakUser() throws Exception {
        String bearerToken = "Bearer " + token("keycloak-123", "test@example.com");
        when(userService.validateUser("keycloak-123", bearerToken))
                .thenReturn(Mono.just(ApiResponse.success(true)));
        WebFilterChain chain = exchange -> Mono.empty();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/activities")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken));

        filter.filter(exchange, chain).block();

        verify(userService, never()).syncUser(bearerToken);
    }

    @Test
    void requestWithoutBearerTokenPassesThroughWithoutSynchronization() {
        WebFilterChain chain = exchange -> Mono.empty();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/swagger-ui.html"));

        filter.filter(exchange, chain).block();

        verify(userService, never()).syncUser(org.mockito.ArgumentMatchers.anyString());
    }

    private String token(String subject, String email) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(subject)
                .claim("email", email)
                .claim("given_name", "Test")
                .claim("family_name", "User")
                .expirationTime(new Date(System.currentTimeMillis() + 60_000))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner("01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
