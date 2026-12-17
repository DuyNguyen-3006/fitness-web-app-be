package com.fitness.configserver;

import org.springframework.beans.factory.annotation.Value;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConfigserverApplicationTests {

	@Value("${local.server.port}")
	private int port;

	@Test
	void contextLoads() {
	}

	@Test
	void servesApplicationConfigurationFromNativeRepository() throws Exception {
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://127.0.0.1:" + port + "/user-service/default"))
				.GET()
				.build();
		HttpResponse<String> response = HttpClient.newHttpClient()
				.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		var body = JsonMapper.builder().build().readTree(response.body());
		assertThat(body.path("name").asText()).isEqualTo("user-service");
		assertThat(body.path("propertySources").size()).isPositive();
	}

	@Test
	void servesMatchingActivityAndAiRabbitMqDlqAndRetryConfiguration() throws Exception {
		HttpClient client = HttpClient.newHttpClient();
		JsonMapper mapper = JsonMapper.builder().build();

		HttpResponse<String> activityRes = client.send(
				HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + "/activity-service/default")).GET().build(),
				HttpResponse.BodyHandlers.ofString());
		HttpResponse<String> aiRes = client.send(
				HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + "/ai-service/default")).GET().build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(activityRes.statusCode()).isEqualTo(200);
		assertThat(aiRes.statusCode()).isEqualTo(200);

		var activitySource = mapper.readTree(activityRes.body()).path("propertySources").get(0).path("source");
		var aiSource = mapper.readTree(aiRes.body()).path("propertySources").get(0).path("source");

		assertThat(activitySource.path("rabbitmq.queue.name").asText()).isEqualTo("activity-queue");
		assertThat(aiSource.path("rabbitmq.queue.name").asText()).isEqualTo("activity-queue");
		assertThat(activitySource.path("rabbitmq.dlx.name").asText()).isEqualTo("fitness-dlx");
		assertThat(aiSource.path("rabbitmq.dlx.name").asText()).isEqualTo("fitness-dlx");
		assertThat(activitySource.path("rabbitmq.dlq.name").asText()).isEqualTo("activity-dlq");
		assertThat(aiSource.path("rabbitmq.dlq.name").asText()).isEqualTo("activity-dlq");
		assertThat(activitySource.path("rabbitmq.dlq.routing.key").asText()).isEqualTo("activity.tracking.dlq");
		assertThat(aiSource.path("rabbitmq.dlq.routing.key").asText()).isEqualTo("activity.tracking.dlq");

		assertThat(aiSource.path("spring.rabbitmq.listener.simple.default-requeue-rejected").asBoolean()).isFalse();
		assertThat(aiSource.path("spring.rabbitmq.listener.simple.retry.enabled").asBoolean()).isTrue();
		assertThat(aiSource.path("spring.rabbitmq.listener.simple.retry.max-retries").asInt()).isEqualTo(3);
	}

}
