package fr.evalio.backend.config;

import fr.evalio.backend.TestcontainersConfiguration;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Pas de documentation d'API en production : « oublier de fermer Swagger en prod expose la carte complète de l'API »
 * (VEN-296). Application complète en profil {@code prod} (variables minimales comme dans
 * {@link DevLoginDisabledInProdTest}, base via Testcontainers) :
 * <ul>
 * <li>configuration par défaut : springdoc coupé, {@code /v3/api-docs} et Swagger UI répondent 404 ou 401 ;</li>
 * <li>même si quelqu'un réactivait springdoc ({@code springdoc.*.enabled=true}), les URL restent fermées : la chaîne de
 * sécurité qui les ouvre n'existe qu'en dev, la chaîne API les refuse (401).</li>
 * </ul>
 */
class OpenApiDisabledInProdTest {

	private static final String[] DOC_URLS = { "/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config",
			"/swagger-ui.html", "/swagger-ui/index.html" };

	abstract static class ProdDocsContract {

		@Autowired
		MockMvc mockMvc;

		@Autowired
		ApplicationContext context;

		@Autowired
		Environment environment;

		@LocalServerPort
		int port;

		@Test
		void docsAreNeverServedToAnonymousUsers() throws Exception {
			for (String url : DOC_URLS) {
				int status = mockMvc.perform(get(url)).andReturn().getResponse().getStatus();
				assertThat(status).as(url).isIn(401, 404);
			}
		}

		@Test
		void docsAreNeverServedByARealServerEither() {
			RestClient client = RestClient.builder().defaultStatusHandler(s -> true, (request, response) -> {
			}).build();
			for (String url : DOC_URLS) {
				ResponseEntity<String> response = client.get()
					.uri("http://localhost:" + port + url)
					.retrieve()
					.toEntity(String.class);
				assertThat(response.getStatusCode().value()).as(url).isIn(401, 404);
				assertThat(response.getBody()).as(url).doesNotContain("\"openapi\"", "<html");
			}
		}

		@Test
		void noDocsSecurityChainExistsInProd() {
			assertThat(context.getBeanNamesForType(org.springframework.security.web.SecurityFilterChain.class))
				.doesNotContain("apiDocs");
		}

	}

	@Nested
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
	class DefaultConfiguration extends ProdDocsContract {

		@Test
		void springdocIsSwitchedOff() {
			assertThat(environment.getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
			assertThat(environment.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("false");
		}

	}

	@Nested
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
			"management.server.port=-1",
			// Mauvaise manipulation simulée : springdoc réactivé en prod. Les URL doivent rester fermées (401).
			"springdoc.api-docs.enabled=true",
			"springdoc.swagger-ui.enabled=true"
	})
	@AutoConfigureMockMvc
	@ActiveProfiles("prod")
	class SpringdocForcedOn extends ProdDocsContract {

		@Test
		void evenGeneratedDocsStayBehindTheApiChain() throws Exception {
			assertThat(mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getStatus()).isEqualTo(401);
		}

	}

}
