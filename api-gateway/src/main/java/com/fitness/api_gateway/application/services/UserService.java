package com.fitness.api_gateway.application.services;

import com.fitness.api_gateway.application.services.dto.UserResponse;
import com.fitness.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {
    private final WebClient userServiceWebClient;

    public Mono<ApiResponse<Boolean>> validateUser(String keycloakId, String bearerToken) {
        return userServiceWebClient.get()
                .uri("/api/users/{userId}/validate", keycloakId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<ApiResponse<Boolean>>() {})
                .onErrorResume(WebClientResponseException.class, e -> {
                    if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                        return Mono.just(ApiResponse.<Boolean>error("User not found"));
                    } else if (e.getStatusCode() == HttpStatus.BAD_REQUEST) {
                        return Mono.just(ApiResponse.<Boolean>error("Invalid request"));
                    }
                    return Mono.just(ApiResponse.<Boolean>error(
                            "An error occurred while validating the user"));
                });
    }

    public Mono<ApiResponse<UserResponse>> syncUser(String bearerToken) {
        return userServiceWebClient.post()
                .uri("/api/users/sync")
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<ApiResponse<UserResponse>>() {})
                .onErrorResume(WebClientResponseException.class, e -> {
                    if (e.getStatusCode() == HttpStatus.BAD_REQUEST) {
                        return Mono.just(ApiResponse.<UserResponse>error("Invalid request"));
                    } else if (e.getStatusCode() == HttpStatus.CONFLICT) {
                        return Mono.just(ApiResponse.<UserResponse>error("Email already exists"));
                    }
                    return Mono.just(ApiResponse.<UserResponse>error(
                            "An error occurred while synchronizing the user"));
                });
    }
}
