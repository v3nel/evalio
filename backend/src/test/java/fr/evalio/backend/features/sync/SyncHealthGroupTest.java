package fr.evalio.backend.features.sync;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import fr.evalio.backend.TestcontainersConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

/**
 * Groupe de santé {@code sync} (issue 34) : {@code /actuator/health/sync} répond 200 UP ou 503 DOWN sans aucun
 * détail, et {@code syncFreshness} reste hors de la santé principale, de liveness et de readiness (sinon une synchro
 * en retard sortirait l'API du trafic). L'indicateur est remplacé par un mock : sa logique est dans
 * {@link SyncFreshnessHealthIndicatorTest}, ici on teste le câblage Actuator réel, sur le port de management.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@ActiveProfiles("test")
class SyncHealthGroupTest {

	@LocalManagementPort
	private int managementPort;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private HealthEndpointGroups groups;

	@Autowired
	private HealthContributorRegistry contributors;

	@MockitoBean
	private SyncFreshnessHealthIndicator syncFreshness;

	private final RestClient restClient = RestClient.builder()
		.defaultStatusHandler(status -> true, (request, response) -> {
		})
		.build();

	@Test
	void syncGroupAnswers200UpWithoutDetails() throws Exception {
		stub(Health.up().build());

		ResponseEntity<String> response = get("/actuator/health/sync");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(statusOnly(response)).isEqualTo("UP");
		assertThat(jsonMapper.readTree(response.getBody()).propertyNames()).containsExactly("status");
	}

	@Test
	void syncGroupAnswers503DownWithoutDetails() throws Exception {
		stub(Health.down().build());

		ResponseEntity<String> response = get("/actuator/health/sync");

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
		assertThat(statusOnly(response)).isEqualTo("DOWN");
		assertThat(jsonMapper.readTree(response.getBody()).propertyNames()).containsExactly("status");
	}

	@Test
	void syncGroupIsPublicWithoutAuthentication() {
		stub(Health.up().build());

		// get() n'envoie aucun en-tête Authorization
		assertThat(get("/actuator/health/sync").getStatusCode()).isEqualTo(HttpStatus.OK);
	}

	@Test
	void staleSyncDoesNotAffectMainHealthLivenessOrReadiness() throws Exception {
		stub(Health.down().build());

		for (String path : new String[] { "/actuator/health", "/actuator/health/liveness",
				"/actuator/health/readiness" }) {
			ResponseEntity<String> response = get(path);

			assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
			assertThat(statusOnly(response)).as(path).isEqualTo("UP");
		}
	}

	@Test
	void syncFreshnessIsNotReachableOutsideTheSyncGroup() {
		stub(Health.down().build());

		assertThat(get("/actuator/health/syncFreshness").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}

	@Test
	void groupMembership() {
		assertThat(contributors.getContributor("syncFreshness")).isNotNull();

		assertThat(groups.get("sync")).isNotNull();
		assertThat(groups.get("sync").isMember("syncFreshness")).isTrue();
		assertThat(groups.get("sync").isMember("db")).isFalse();
		assertThat(groups.getPrimary().isMember("syncFreshness")).isFalse();
		assertThat(groups.getPrimary().isMember("db")).isTrue();
		assertThat(groups.get("readiness").isMember("syncFreshness")).isFalse();
		assertThat(groups.get("readiness").isMember("scoDoc")).isFalse();
		assertThat(groups.get("readiness").isMember("readinessState")).isTrue();
		assertThat(groups.get("readiness").isMember("db")).isTrue();
		assertThat(groups.get("liveness").isMember("syncFreshness")).isFalse();
	}

	private void stub(Health health) {
		when(syncFreshness.health()).thenReturn(health);
		when(syncFreshness.health(anyBoolean())).thenReturn(health);
	}

	/**
	 * Corps JSON sans composants ni détails (ni dates, ni compteurs) ; la santé principale ajoute seulement la liste des
	 * noms de groupes.
	 */
	private String statusOnly(ResponseEntity<String> response) throws Exception {
		JsonNode body = jsonMapper.readTree(response.getBody());
		assertThat(body.propertyNames()).containsAnyOf("status").doesNotContain("components", "details");
		return body.get("status").asString();
	}

	private ResponseEntity<String> get(String path) {
		return restClient.get().uri("http://localhost:" + managementPort + path).retrieve().toEntity(String.class);
	}

}
