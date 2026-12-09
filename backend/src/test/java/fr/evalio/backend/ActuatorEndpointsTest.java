package fr.evalio.backend;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"management.server.port=0",
				"spring.security.user.name=actuator-test",
				"spring.security.user.password=actuator-secret"
		}
)
@AutoConfigureMetrics
@ActiveProfiles("test")
class ActuatorEndpointsTest {

	@LocalServerPort
	private int serverPort;

	@LocalManagementPort
	private int managementPort;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private HealthEndpointGroups healthGroups;

	@Autowired
	private HealthContributorRegistry healthContributors;

	private final RestClient restClient = RestClient.builder()
		.defaultStatusHandler(status -> true, (request, response) -> {
		})
		.build();

	@Test
	void managementServerRunsOnSeparatePort() {
		assertThat(managementPort).isPositive().isNotEqualTo(serverPort);
	}

	@Test
	void healthEndpointReturnsUpWithoutDetails() throws Exception {
		ResponseEntity<String> response = getFromManagement("/actuator/health");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		JsonNode body = jsonMapper.readTree(response.getBody());
		assertThat(body.get("status").asString()).isEqualTo("UP");
		assertThat(body.has("components")).isFalse();
		assertThat(body.has("details")).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/actuator/health/liveness", "/actuator/health/readiness" })
	void healthProbesReturnUp(String path) throws Exception {
		ResponseEntity<String> response = getFromManagement(path);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		JsonNode body = jsonMapper.readTree(response.getBody());
		assertThat(body.get("status").asString()).isEqualTo("UP");
	}

	@Test
	void scoDocHealthIsReportedButNotPartOfProbes() {
		assertThat(healthContributors.getContributor("scoDoc")).isNotNull();
		assertThat(healthGroups.getPrimary().isMember("scoDoc")).isTrue();
		assertThat(healthGroups.get("readiness").isMember("scoDoc")).isFalse();
		assertThat(healthGroups.get("liveness").isMember("scoDoc")).isFalse();
	}

	@Test
	void infoEndpointIsExposed() {
		ResponseEntity<String> response = getFromManagementAuthenticated("/actuator/info");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
	}

	@Test
	void nonHealthEndpointsRequireAuthenticationAndAnswerJson() {
		ResponseEntity<String> response = getFromManagement("/actuator/prometheus");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
		assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(response.getBody()).contains("\"code\":\"UNAUTHENTICATED\"");
	}

	@Test
	void metricsEndpointExposesJvmMetrics() throws Exception {
		ResponseEntity<String> response = getFromManagementAuthenticated("/actuator/metrics");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		JsonNode body = jsonMapper.readTree(response.getBody());
		assertThat(body.has("names")).isTrue();
		assertThat(body.get("names").size()).isPositive();
	}

	@Test
	void prometheusEndpointExposesScrapeFormat() {
		ResponseEntity<String> response = getFromManagementAuthenticated("/actuator/prometheus");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).isNotNull();
		assertThat(response.getHeaders().getContentType().toString()).startsWith("text/plain");
		assertThat(response.getBody()).contains("jvm_memory_used_bytes");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/actuator/env",
			"/actuator/beans",
			"/actuator/configprops",
			"/actuator/mappings",
			"/actuator/loggers",
			"/actuator/heapdump",
			"/actuator/threaddump"
	})
	void sensitiveEndpointsAreNotExposed(String path) {
		ResponseEntity<String> response = getFromManagementAuthenticated(path);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}

	@Test
	void actuatorHealthIsNotExposedOnMainApplicationPort() {
		ResponseEntity<String> response = restClient.get()
			.uri("http://localhost:" + serverPort + "/actuator/health")
			.headers(headers -> headers.setBasicAuth("actuator-test", "actuator-secret"))
			.retrieve()
			.toEntity(String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}

	private ResponseEntity<String> getFromManagement(String path) {
		return restClient.get()
			.uri("http://localhost:" + managementPort + path)
			.retrieve()
			.toEntity(String.class);
	}

	private ResponseEntity<String> getFromManagementAuthenticated(String path) {
		return restClient.get()
			.uri("http://localhost:" + managementPort + path)
			.headers(headers -> headers.setBasicAuth("actuator-test", "actuator-secret"))
			.retrieve()
			.toEntity(String.class);
	}

}