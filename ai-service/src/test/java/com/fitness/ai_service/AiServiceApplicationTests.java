package com.fitness.ai_service;

import com.fitness.ai_service.domain.models.Recommendation;
import com.fitness.ai_service.domain.models.RecommendationItem;
import com.fitness.ai_service.domain.models.RecommendationPriority;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
		"AI_MONGODB_URI=mongodb://localhost:27017",
		"eureka.client.enabled=false",
		"spring.rabbitmq.listener.simple.auto-startup=false",
		"spring.rabbitmq.dynamic=false"
})
class AiServiceApplicationTests {
	@Autowired
	private MongoDatabaseFactory mongoDatabaseFactory;

	@Value("${spring.application.name}")
	private String applicationName;

	@Value("${spring.mongodb.database}")
	private String databaseName;

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private MappingMongoConverter mappingMongoConverter;

	@Test
	void contextLoads() {
		assertThat(applicationName).isEqualTo("ai-service");
		assertThat(databaseName).isEqualTo("fitness_recommendation_db");
		assertThat(mongoDatabaseFactory.getMongoDatabase().getName())
				.isEqualTo("fitness_recommendation_db");
	}

	@Test
	void swaggerUiAndApiDocsAreAvailable() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
		int swaggerStatus = mvc.perform(get("/swagger-ui.html")).andReturn().getResponse().getStatus();
		int swaggerPageStatus = mvc.perform(get("/swagger-ui/index.html")).andReturn().getResponse().getStatus();
		int docsStatus = mvc.perform(get("/v3/api-docs"))
				.andExpect(jsonPath("$.servers[0].url").value("/"))
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
				.andExpect(jsonPath("$.security[0].bearerAuth").isArray())
				.andReturn().getResponse().getStatus();
		int faviconStatus = mvc.perform(get("/favicon.ico")).andReturn().getResponse().getStatus();

		assertThat(swaggerStatus).isBetween(200, 399);
		assertThat(swaggerPageStatus).isEqualTo(200);
		assertThat(docsStatus).isEqualTo(200);
		assertThat(faviconStatus).isEqualTo(404);
	}

	@Test
	void springContextRegistersLegacyRecommendationItemConverters() {
		Document legacyDoc = new Document()
				.append("_id", "rec-ctx")
				.append("userId", "user-1")
				.append("activityId", "act-1")
				.append("improvements", List.of("Area: Pacing, Recommendation: Start easy"))
				.append("suggestions", List.of(
						new Document("area", "Easy Run").append("detail", "20m zone 2").append("priority", "HIGH")));

		Recommendation recommendation = mappingMongoConverter.read(Recommendation.class, legacyDoc);

		assertThat(recommendation.getImprovements()).containsExactly(
				new RecommendationItem("Pacing", "Start easy", RecommendationPriority.MEDIUM));
		assertThat(recommendation.getSuggestions()).containsExactly(
				new RecommendationItem("Easy Run", "20m zone 2", RecommendationPriority.HIGH));
	}

}
