package com.fitness.api_gateway.infrastructure.security;

import com.fitness.api_gateway.application.services.UserService;
import com.fitness.api_gateway.application.services.dto.UserRequest;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@Slf4j
@RequiredArgsConstructor
public class KeycloakUserSyncFilter implements WebFilter {
    private final UserService userService;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String token = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        if (token == null || token.isBlank()) {
            return chain.filter(exchange);
        }

        UserRequest userRequest = getUserDetail(token);
        if (userRequest == null
                || userRequest.getKeycloakId() == null
                || userRequest.getKeycloakId().isBlank()) {
            return Mono.error(new RuntimeException("Cannot read user details from token"));
        }

        String keycloakId = userRequest.getKeycloakId();
        return userService.validateUser(keycloakId, token)
                .flatMap(response -> {
                    if (!response.success()) {
                        return Mono.<Void>error(new RuntimeException(response.message()));
                    }

                    boolean exists = Boolean.TRUE.equals(response.data());
                    if (exists) {
                        log.info("Keycloak user found: {}, proceeding with request", keycloakId);
                        return Mono.<Void>empty();
                    }

                    return userService.syncUser(token)
                            .flatMap(syncResponse -> {
                                if (!syncResponse.success() || syncResponse.data() == null) {
                                    return Mono.<Void>error(
                                            new RuntimeException(syncResponse.message()));
                                }

                                log.info("Keycloak user synchronized: {}", keycloakId);
                                return Mono.<Void>empty();
                            });
                })
                .then(Mono.defer(() -> {
                    ServerHttpRequest mutatedRequest = exchange.getRequest()
                            .mutate()
                            .headers(headers -> headers.set("X-User-Id", keycloakId))
                            .build();

                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                }));
    }

    private UserRequest getUserDetail(String token) {
        try {
            String tokenWithoutBearer = token.replace("Bearer ", "").trim();
            JWTClaimsSet claims = SignedJWT.parse(tokenWithoutBearer).getJWTClaimsSet();

            UserRequest userRequest = new UserRequest();
            userRequest.setEmail(claims.getStringClaim("email"));
            userRequest.setKeycloakId(claims.getStringClaim("sub"));
            userRequest.setFirstName(claims.getStringClaim("given_name"));
            userRequest.setLastName(claims.getStringClaim("family_name"));
            return userRequest;
        } catch (Exception e) {
            log.error("Error occurred while fetching user details from token", e);
            return null;
        }
    }
}
