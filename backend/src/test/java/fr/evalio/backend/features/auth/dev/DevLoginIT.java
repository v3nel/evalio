package fr.evalio.backend.features.auth.dev;

import java.util.UUID;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.features.auth.PrincipalTestController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Faux login de dev sur la vraie base : même compte, même lien et mêmes rôles qu'un login CAS. Profil {@code dev}
 * (faux login, {@code dev-admin} administrateur) puis {@code test} (pas de Docker Compose).
 */
@Import({ TestcontainersConfiguration.class, PrincipalTestController.class })
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({ "dev", "test" })
class DevLoginIT {

	/** NIP de Camille Martin dans {@code mock/grades-source.json}. */
	private static final String NIP_CAMILLE = "22408751";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcClient jdbc;

	private UUID camille;

	private UUID semester;

	@BeforeEach
	void seed() {
		jdbc.sql("delete from audit_log").update();
		jdbc.sql("delete from app_user").update();
		jdbc.sql("delete from academic_year").update();
		UUID year = jdbc.sql("""
				insert into academic_year (label, start_date, end_date, purge_on)
				values ('2026-2027', date '2026-09-01', date '2027-08-31', date '2099-08-20') returning id""")
			.query(UUID.class)
			.single();
		semester = jdbc.sql("""
				insert into semester (scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date,
				                      dept_acronym)
				values (900001, :year, 'S1', 'Semestre 1', date '2026-09-01', date '2027-01-31', 'INFO') returning id""")
			.param("year", year)
			.query(UUID.class)
			.single();
		camille = jdbc.sql("""
				insert into student (scodoc_etudid, nip, email, first_name, last_name, academic_year_id, last_synced_at)
				values (990001, :nip, 'camille.martin@etu.umontpellier.fr', 'Camille', 'Martin', :year, now())
				returning id""")
			.param("nip", NIP_CAMILLE)
			.param("year", year)
			.query(UUID.class)
			.single();
		jdbc.sql("insert into enrollment (student_id, semester_id, group_label, state) values (:s, :sem, 'S4', 'I')")
			.param("s", camille)
			.param("sem", semester)
			.update();
	}

	@Test
	void numericAsLinksTheMockStudentWithThatNip() throws Exception {
		MockHttpSession session = login(NIP_CAMILLE);

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(camille.toString()));
	}

	@Test
	void meReturnsTheProfileOfTheMockStudent() throws Exception {
		MockHttpSession session = login(NIP_CAMILLE);

		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", aMapWithSize(8)))
			.andExpect(jsonPath("$.firstName").value("Camille"))
			.andExpect(jsonPath("$.lastName").value("Martin"))
			.andExpect(jsonPath("$.email").value("camille.martin@etu.umontpellier.fr"))
			.andExpect(jsonPath("$.nip").value(NIP_CAMILLE))
			.andExpect(jsonPath("$.formation").value("BUT Informatique"))
			.andExpect(jsonPath("$.group").value("S4"))
			.andExpect(jsonPath("$.campus").value("IUT Montpellier-Sète"))
			.andExpect(jsonPath("$.currentSemesterId").value(semester.toString()));
	}

	@Test
	void devAdminIsAdminWithoutStudent() throws Exception {
		MockHttpSession session = login("dev-admin");

		mockMvc.perform(get("/api/admin/test-ping").session(session)).andExpect(status().isOk());
		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	private MockHttpSession login(String as) throws Exception {
		return (MockHttpSession) mockMvc.perform(get("/api/dev/login").param("as", as))
			.andExpect(status().isOk())
			.andReturn()
			.getRequest()
			.getSession(false);
	}

}
