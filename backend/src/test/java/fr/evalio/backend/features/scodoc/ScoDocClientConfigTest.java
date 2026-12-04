package fr.evalio.backend.features.scodoc;

import java.time.Duration;

import fr.evalio.backend.config.EvalioProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScoDocClientConfigTest {

	@Test
	void usesDepartmentRouteWhenDeptIsSet() {
		assertThat(ScoDocClientConfig.apiBaseUrl(scodoc("https://scodoc.example.org/", "INFO")))
			.isEqualTo("https://scodoc.example.org/ScoDoc/INFO/api");
	}

	@Test
	void usesGlobalRouteWhenDeptIsBlank() {
		assertThat(ScoDocClientConfig.apiBaseUrl(scodoc("https://scodoc.example.org", " ")))
			.isEqualTo("https://scodoc.example.org/ScoDoc/api");
	}

	@Test
	void neverPrintsThePassword() {
		assertThat(scodoc("https://scodoc.example.org", "INFO")).asString()
			.doesNotContain("mot-de-passe")
			.contains("******");
	}

	private static EvalioProperties.Scodoc scodoc(String baseUrl, String dept) {
		return new EvalioProperties.Scodoc(baseUrl, dept, "svc", "mot-de-passe", Duration.ofSeconds(5),
				Duration.ofSeconds(30));
	}

}
