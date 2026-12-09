package fr.evalio.backend.features.user.export;

import fr.evalio.backend.support.AbstractMeIT;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sans aucun mock ni propriété, avec la vraie configuration ({@code evalio.feature-flags.defaults[grades-export]=false}
 * de {@code application.yml}) : l'export est fermé par défaut, y compris pour un compte sans étudiant lié (le flag est
 * contrôlé avant tout, donc 404 et non 403). Partage le contexte Spring des autres tests {@code /api/me/**}.
 */
class ExportFlagDefaultIT extends AbstractMeIT {

	@Test
	void exportIsClosedByDefault() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/me/export").with(asStudent(unlinked))).andExpect(status().isNotFound());

		Integer audited = jdbc.sql("select count(*) from audit_log where action = 'EXPORT'")
			.query(Integer.class)
			.single();
		assertThat(audited).isZero();
	}

}
