package com.fitness.api_gateway.infrastructure.security;

import com.fitness.api_gateway.application.services.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayCorsTest {
    private static final String FRONTEND_ORIGIN = "http://localhost:5173";
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"/api/activity", "/api/activities"})
    void preflightSucceedsWithoutTokenOrUserSynchronization(String path) throws Exception {
        var response = preflight(path, FRONTEND_ORIGIN);

        assertEquals(200, response.statusCode());
        assertEquals(FRONTEND_ORIGIN, header(response, "Access-Control-Allow-Origin"));
        assertEquals("true", header(response, "Access-Control-Allow-Credentials"));
        assertTrue(header(response, "Access-Control-Allow-Methods").contains("POST"));
        String allowedHeaders = header(response, "Access-Control-Allow-Headers").toLowerCase(java.util.Locale.ROOT);
        assertTrue(allowedHeaders.contains("authorization"));
        assertTrue(allowedHeaders.contains("content-type"));
        assertTrue(allowedHeaders.contains("x-user-id"));
        verifyNoInteractions(userService, jwtDecoder);
    }

    @Test
    void actualRequestStillRequiresAuthenticationAndIncludesCorsHeaders() throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/activities"))
                .header("Origin", FRONTEND_ORIGIN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        var response = client.send(request, HttpResponse.BodyHandlers.discarding());

        assertEquals(401, response.statusCode());
        assertEquals(FRONTEND_ORIGIN, header(response, "Access-Control-Allow-Origin"));
        verifyNoInteractions(userService, jwtDecoder);
    }

    @Test
    void preflightRejectsUnconfiguredOrigin() throws Exception {
        var response = preflight("/api/activities", "http://localhost:5174");

        assertEquals(403, response.statusCode());
        assertTrue(response.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
        verifyNoInteractions(userService, jwtDecoder);
    }

    @Test
    void internalUserEndpointsAreDeniedEvenForAuthenticatedUsers() throws Exception {
        var claims = new com.nimbusds.jwt.JWTClaimsSet.Builder()
                .subject("attacker-sub")
                .claim("email", "attacker@example.com")
                .build();
        var signedJwt = new com.nimbusds.jwt.SignedJWT(
                new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.HS256), claims);
        signedJwt.sign(new com.nimbusds.jose.crypto.MACSigner("01234567890123456789012345678901"));
        String token = signedJwt.serialize();

        var springJwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue(token)
                .header("alg", "HS256")
                .subject("attacker-sub")
                .claim("email", "attacker@example.com")
                .build();
        org.mockito.Mockito.when(jwtDecoder.decode(token)).thenReturn(reactor.core.publisher.Mono.just(springJwt));
        org.mockito.Mockito.when(userService.validateUser("attacker-sub", "Bearer " + token))
                .thenReturn(reactor.core.publisher.Mono.just(com.fitness.common.api.ApiResponse.success(true)));

        var authedRequest = HttpRequest.newBuilder(uri("/api/users/internal/victim-1/fitness-profile"))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        var authedResponse = client.send(authedRequest, HttpResponse.BodyHandlers.discarding());
        assertEquals(403, authedResponse.statusCode());

        var unauthedRequest = HttpRequest.newBuilder(uri("/api/users/internal/victim-1/fitness-profile"))
                .GET()
                .build();
        var unauthedResponse = client.send(unauthedRequest, HttpResponse.BodyHandlers.discarding());
        assertEquals(401, unauthedResponse.statusCode());
    }

    @Test
    void preflightAllowsPatchForNotificationEndpoints() throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/notifications/read-all"))
                .header("Origin", FRONTEND_ORIGIN)
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "authorization,content-type,x-user-id")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();

        var response = client.send(request, HttpResponse.BodyHandlers.discarding());

        assertEquals(200, response.statusCode());
        assertEquals(FRONTEND_ORIGIN, header(response, "Access-Control-Allow-Origin"));
        assertTrue(header(response, "Access-Control-Allow-Methods").contains("PATCH"));
        verifyNoInteractions(userService, jwtDecoder);
    }

    private HttpResponse<Void> preflight(String path, String origin) throws Exception {
        var request = HttpRequest.newBuilder(uri(path))
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type,x-user-id")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(request, HttpResponse.BodyHandlers.discarding());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElse("");
    }
}
