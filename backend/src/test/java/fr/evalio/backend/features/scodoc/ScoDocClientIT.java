package fr.evalio.backend.features.scodoc;

import java.util.List;

import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Appelle le vrai ScoDoc, en lecture seule. Désactivé tant que les identifiants ne sont pas fournis :
 * <pre>
 * EVALIO_SCODOC_BASE_URL=https://scodoc... EVALIO_SCODOC_DEPT=INFO \
 * EVALIO_SCODOC_USERNAME=... EVALIO_SCODOC_PASSWORD=... ./gradlew test --tests '*ScoDocClientIT'
 * </pre>
 * Rien n'est affiché : seuls des comptages et des identifiants techniques sont vérifiés.
 */
@SpringBootTest(
		classes = ScoDocClientIT.Config.class,
		properties = {
				"evalio.scodoc.base-url=${EVALIO_SCODOC_BASE_URL}",
				"evalio.scodoc.dept=${EVALIO_SCODOC_DEPT:INFO}",
				"evalio.scodoc.username=${EVALIO_SCODOC_USERNAME}",
				"evalio.scodoc.password=${EVALIO_SCODOC_PASSWORD}"
		})
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "EVALIO_SCODOC_USERNAME", matches = ".+")
class ScoDocClientIT {

	@Autowired
	private ScoDocAuth auth;

	@Autowired
	private ScoDocClient client;

	@Test
	void obtainsTokenAndReadsCurrentSemesters() {
		assertThat(auth.token()).isNotBlank();

		List<FormSemestreDto> courants = client.formsemestresCourants();
		assertThat(courants).allSatisfy(formsemestre -> assertThat(formsemestre.id()).isPositive());

		if (!courants.isEmpty()) {
			long formsemestreId = courants.getFirst().id();
			assertThat(client.formsemestre(formsemestreId).id()).isEqualTo(formsemestreId);
			assertThat(client.programme(formsemestreId).ues()).isNotNull();
			assertThat(client.etudiants(formsemestreId)).allSatisfy(etudiant -> assertThat(etudiant.id()).isPositive());
		}
	}

	@Configuration(proxyBeanMethods = false)
	@Import(ScoDocTestConfiguration.class)
	static class Config {

	}

}
