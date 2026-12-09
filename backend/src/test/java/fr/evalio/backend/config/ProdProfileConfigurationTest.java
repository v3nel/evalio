package fr.evalio.backend.config;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garde-fous de configuration pour l'exécution en conteneur derrière Caddy (VEN-297).
 */
class ProdProfileConfigurationTest {

	@Test
	void noDefaultProfileSoAnUnsetProfileNeverFallsBackToDev() throws IOException {
		PropertySource<?> common = load("application.yml");

		assertThat(common.getProperty("spring.profiles.default")).isNull();
		assertThat(common.getProperty("spring.profiles.active")).isNull();
	}

	@Test
	void prodTrustsProxyHeadersAndShutsDownGracefully() throws IOException {
		PropertySource<?> prod = load("application-prod.yml");

		assertThat(prod.getProperty("server.forward-headers-strategy")).hasToString("framework");
		assertThat(prod.getProperty("server.shutdown")).hasToString("graceful");
		assertThat(prod.getProperty("spring.task.scheduling.shutdown.await-termination")).hasToString("true");
	}

	@Test
	void prodKeepsActuatorOnTheInternalManagementPort() throws IOException {
		PropertySource<?> prod = load("application-prod.yml");

		assertThat(prod.getProperty("management.server.port")).hasToString("8081");
	}

	private static PropertySource<?> load(String name) throws IOException {
		List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(name, new ClassPathResource(name));
		assertThat(sources).hasSize(1);
		return sources.getFirst();
	}

}
