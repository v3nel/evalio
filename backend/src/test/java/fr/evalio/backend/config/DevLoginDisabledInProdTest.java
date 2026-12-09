package fr.evalio.backend.config;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.features.auth.dev.DevLoginController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Démarre l'application complète en profil {@code prod} (variables minimales fournies ici, base via
 * Testcontainers) et vérifie que le faux login de dev n'y existe pas.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"DB_URL=jdbc:postgresql://overridden-by-testcontainers/evalio",
		"DB_USER=unused",
		"DB_PASSWORD=unused",
		"EVALIO_CAS_SERVER_URL=https://cas.example.org/cas",
		"EVALIO_CAS_SERVICE_URL=https://evalio.example.org/login/cas",
		"EVALIO_CAS_KEY=test-only-key",
		"EVALIO_FEATURE_FLAGS_USER_SALT=test-only-salt",
		"EVALIO_SCODOC_BASE_URL=https://scodoc.example.org",
		"EVALIO_SCODOC_DEPT=INFO",
		"EVALIO_SYNC_ENABLED=false",
		"management.server.port=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class DevLoginDisabledInProdTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ApplicationContext context;

	@LocalServerPort
	private int port;

	private final RestClient restClient = RestClient.builder()
		.defaultStatusHandler(status -> true, (request, response) -> {
		})
		.build();

	@Test
	void devLoginControllerIsNotRegistered() {
		assertThat(context.getBeanNamesForType(DevLoginController.class)).isEmpty();
	}

	@Test
	void devLoginEndpointIsNeverReachable() throws Exception {
		int status = mockMvc.perform(get("/api/dev/login").param("as", "x"))
			.andReturn()
			.getResponse()
			.getStatus();

		assertThat(status).isIn(401, 404);
	}

	@Test
	void apiRequiresAuthenticationAndAnswersJson() throws Exception {
		mockMvc.perform(get("/api/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void casLoginIsEnabledByDefaultInProd() throws Exception {
		mockMvc.perform(get("/api/auth/cas/login"))
			.andExpect(status().isFound())
			.andExpect(header().string("Location",
					"https://cas.example.org/cas/login?service=https%3A%2F%2Fevalio.example.org%2Flogin%2Fcas"));
	}

	@Test
	void csrfEndpointIsPublic() throws Exception {
		mockMvc.perform(get("/api/auth/csrf"))
			.andExpect(status().isNoContent())
			.andExpect(cookie().exists("XSRF-TOKEN"));
	}

	@Test
	void realServerAnswers401JsonWithoutRedirect() {
		ResponseEntity<String> response = restClient.get()
			.uri("http://localhost:" + port + "/api/me")
			.retrieve()
			.toEntity(String.class);

		assertThat(response.getStatusCode().value()).isEqualTo(401);
		assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(response.getHeaders().getFirst(HttpHeaders.LOCATION)).isNull();
		// Un appel anonyme refusé ne crée pas de session (seul le cookie XSRF-TOKEN de csrf.spa() est posé).
		assertThat(response.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE))
			.noneMatch(c -> c.startsWith("EVALIO_SESSION=") || c.startsWith("JSESSIONID="));
		assertThat(response.getBody()).contains("\"code\":\"UNAUTHENTICATED\"");
	}

}
