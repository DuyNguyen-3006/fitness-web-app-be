package com.fitness.ai_service.application.services;

import com.fitness.ai_service.application.dto.GeminiGenerationResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeminiServiceTest {
    private final AtomicReference<String> responseBody = new AtomicReference<>();
    private final AtomicReference<RecordedRequest> request = new AtomicReference<>();
    private HttpServer server;
    private GeminiService service;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/generateContent", exchange -> {
            try {
                request.set(new RecordedRequest(
                        exchange.getRequestMethod(),
                        exchange.getRequestHeaders().getFirst("x-goog-api-key"),
                        exchange.getRequestHeaders().getFirst("Content-Type"),
                        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)
                ));
                byte[] response = responseBody.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            } finally {
                exchange.close();
            }
        });
        server.start();
        String apiUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/generateContent";
        service = new GeminiService(WebClient.builder(), apiUrl, "test-api-key");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsGeminiJsonAndReturnsGeneratedText() throws Exception {
        responseBody.set("""
                {"candidates":[{"content":{"parts":[{"text":"Keep a steady pace."}]}}],
                 "usageMetadata":{"promptTokenCount":249,"candidatesTokenCount":680,"totalTokenCount":929}}
                """);

        GeminiGenerationResult answer = service.getGeminiResponse("How should I pace a 5 km run?");

        assertThat(answer.text()).isEqualTo("Keep a steady pace.");
        assertThat(answer.totalTokenCount()).isEqualTo(929);
        RecordedRequest sent = request.get();
        assertThat(sent.method()).isEqualTo("POST");
        assertThat(sent.apiKey()).isEqualTo("test-api-key");
        assertThat(sent.contentType()).startsWith("application/json");

        JsonMapper mapper = JsonMapper.builder().build();
        assertThat(mapper.readTree(sent.body())).isEqualTo(mapper.readTree("""
                {"contents":[{"parts":[{"text":"How should I pace a 5 km run?"}]}]}
                """));
    }

    @Test
    void reportsWhenGeminiReturnsNoText() {
        for (String body : new String[] {
                "{\"candidates\":[]}",
                "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}"
        }) {
            responseBody.set(body);
            assertThatThrownBy(() -> service.getGeminiResponse("Training advice"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Gemini");
        }
    }

    @Test
    void reportsMissingGeminiConfiguration() {
        GeminiService unconfigured = new GeminiService(WebClient.builder(), "", "");

        assertThatThrownBy(() -> unconfigured.getGeminiResponse("question"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GEMINI_API_URL")
                .hasMessageContaining("GEMINI_API_KEY");
    }

    @Test
    void trimsWhitespaceAroundGeminiEndpoint() {
        responseBody.set("""
                {"candidates":[{"content":{"parts":[{"text":"Take a rest day if needed."}]}}]}
                """);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/generateContent";
        GeminiService trimmed = new GeminiService(WebClient.builder(), "  " + url + "  ", "test-api-key");

        GeminiGenerationResult answer = trimmed.getGeminiResponse("Recovery advice");
        assertThat(answer.text()).isEqualTo("Take a rest day if needed.");
        assertThat(answer.totalTokenCount()).isNull();
    }

    @Test
    void rejectsSearchUrlWithoutExposingItsQuery() {
        String valueInUrl = "private-token-in-search-query";

        assertThatThrownBy(() -> new GeminiService(WebClient.builder(),
                " https://www.google.com/search?q=curl&key=" + valueInUrl, "test-api-key"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GEMINI_API_URL")
                .satisfies(error -> assertThat(error.getMessage()).doesNotContain(valueInUrl));
    }

    private record RecordedRequest(String method, String apiKey, String contentType, String body) {
    }
}
