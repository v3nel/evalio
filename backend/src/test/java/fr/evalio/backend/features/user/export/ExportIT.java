package fr.evalio.backend.features.user.export;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.featureflags.FeatureFlag;
import fr.evalio.backend.featureflags.FeatureFlags;
import fr.evalio.backend.support.AbstractMeIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/export} (issue 25, droit d'accès RGPD).
 *
 * <p>
 * Le flag {@code grades-export} est piloté par un {@link MockitoBean} plutôt que par
 * {@code @TestPropertySource(defaults[grades-export]=true)} : un seul second contexte Spring pour toute la classe, et
 * les tests « flag éteint » et « flag allumé » cohabitent. Le câblage réel clé {@code grades-export} ↔ défauts est
 * couvert par {@code ConfigCatConfigurationTest} et {@link ExportFlagDefaultIT} (flag éteint par défaut, sans mock).
 *
 * <p>
 * Jeu de données en plus de {@link AbstractMeIT} : dans le module partagé de S1, A a 12,34 et B 13,37 ; B seul a un
 * module et une évaluation dans S3 (17,89 de moyenne de module). A a des réglages modifiés.
 */
class ExportIT extends AbstractMeIT {

	@MockitoBean
	FeatureFlags featureFlags;

	private UUID moduleShared;

	private UUID moduleOnlyB;

	private UUID ueShared;

	@BeforeEach
	void seedExportData() {
		when(featureFlags.isEnabled(FeatureFlag.GRADES_EXPORT)).thenReturn(true);

		ueShared = insertUe(semesterShared, "UE1.1", "Réaliser un développement", 1);
		moduleShared = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		setModuleCoefficient(moduleShared, ueShared, "1");
		UUID tp = insertEvaluation(moduleShared, "TP1 Java", "TP", LocalDate.of(2026, 10, 5), "2");
		insertGrade(a, tp, "NOTE", "12.34", Instant.parse("2026-10-06T08:00:00Z"));
		insertGrade(b, tp, "NOTE", "13.37", Instant.parse("2026-10-06T08:00:00Z"));
		insertModuleAverage(a, semesterShared, moduleShared, "12.34", "10.5", 30);
		insertModuleAverage(b, semesterShared, moduleShared, "13.37", "10.5", 30);
		insertUeAverage(a, semesterShared, ueShared, "12.34");
		jdbc.sql("update official_average set rank = 7 where student_id = :s and scope = 'UE'")
			.param("s", a.studentId())
			.update();

		moduleOnlyB = insertModule(semesterOnlyB, "R3.99", "Module secret de Bruno", "RESSOURCE", 1);
		UUID evalB = insertEvaluation(moduleOnlyB, "DS secret", "DS", LocalDate.of(2026, 10, 20), "1");
		insertGrade(b, evalB, "NOTE", "16.66", Instant.parse("2026-10-21T08:00:00Z"));
		insertModuleAverage(b, semesterOnlyB, moduleOnlyB, "17.89", "9.9", 25);

		jdbc.sql("insert into user_settings (user_id, theme, notify_on_new_grade) values (:u, 'dark', true)")
			.param("u", a.userId())
			.update();
	}

	@Test
	void exportOfAContainsNothingFromB() throws Exception {
		String body = mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		Map<String, Object> bStudent = jdbc.sql("select nip, email from student where id = :id")
			.param("id", b.studentId())
			.query()
			.singleRow();
		assertThat(body)
			// Sanity : l'export n'est pas vide, sinon les absences ci-dessous ne prouvent rien.
			.contains("Alice", "12.34", "TP1 Java")
			// Identité et identifiants de B.
			.doesNotContain(b.studentId().toString(), b.userId().toString(), "Bruno", "Bbb")
			.doesNotContain((String) bStudent.get("nip"), (String) bStudent.get("email"))
			// Ce qui n'appartient qu'à B : son semestre, son module, ses notes et ses moyennes.
			.doesNotContain(semesterOnlyB.toString(), "R3.99", "Module secret", "DS secret")
			.doesNotContain("13.37", "16.66", "17.89");
	}

	@Test
	void exportExposesNoInternalIdentifier() throws Exception {
		String body = mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		Map<String, Object> aStudent = jdbc.sql("select scodoc_etudid from student where id = :id")
			.param("id", a.studentId())
			.query()
			.singleRow();
		String casUid = jdbc.sql("select cas_uid from app_user where id = :id")
			.param("id", a.userId())
			.query(String.class)
			.single();
		assertThat(body)
			.doesNotContain(casUid, a.studentId().toString(), a.userId().toString())
			.doesNotContain("\"" + aStudent.get("scodoc_etudid") + "\"")
			.doesNotContainIgnoringCase("scodoc_")
			.doesNotContainIgnoringCase("casUid")
			.doesNotContainIgnoringCase("etudid")
			.doesNotContainIgnoringCase("hash")
			.doesNotContain("password");
	}

	@Test
	void exportContainsAllDataOfTheStudent() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.generatedAt").value("2026-11-15T10:00:00Z"))
			.andExpect(jsonPath("$.account.role").value("STUDENT"))
			.andExpect(jsonPath("$.account.createdAt").isString())
			.andExpect(jsonPath("$.account.lastLoginAt").isString())
			.andExpect(jsonPath("$.profile.firstName").value("Alice"))
			.andExpect(jsonPath("$.profile.lastName").value("Aaa"))
			.andExpect(jsonPath("$.profile.email").isString())
			.andExpect(jsonPath("$.profile.nip").isString())
			.andExpect(jsonPath("$.profile.group").value("G1"))
			.andExpect(jsonPath("$.settings.theme").value("dark"))
			.andExpect(jsonPath("$.settings.notifyOnNewGrade").value(true))
			.andExpect(jsonPath("$.enrollments.length()").value(2))
			.andExpect(jsonPath("$.enrollments[0].semesterCode").value("S1"))
			.andExpect(jsonPath("$.enrollments[0].group").value("G1"))
			.andExpect(jsonPath("$.enrollments[0].state").value("I"))
			.andExpect(jsonPath("$.enrollments[0].academicYear").value("2026-2027"))
			.andExpect(jsonPath("$.enrollments[1].semesterCode").value("S2"))
			.andExpect(jsonPath("$.grades.length()").value(1))
			.andExpect(jsonPath("$.grades[0].moduleCode").value("R1.01"))
			.andExpect(jsonPath("$.grades[0].evaluationTitle").value("TP1 Java"))
			.andExpect(jsonPath("$.grades[0].evaluationType").value("TP"))
			.andExpect(jsonPath("$.grades[0].evaluationDate").value("2026-10-05"))
			.andExpect(jsonPath("$.grades[0].status").value("NOTE"))
			.andExpect(jsonPath("$.grades[0].score").value(12.34))
			.andExpect(jsonPath("$.grades[0].maxScore").value(20.0))
			.andExpect(jsonPath("$.officialAverages.length()").value(2))
			// Tri : par semestre, puis portée (MODULE avant UE).
			.andExpect(jsonPath("$.officialAverages[0].scope").value("MODULE"))
			.andExpect(jsonPath("$.officialAverages[0].moduleCode").value("R1.01"))
			.andExpect(jsonPath("$.officialAverages[0].value").value(12.34))
			.andExpect(jsonPath("$.officialAverages[1].scope").value("UE"))
			.andExpect(jsonPath("$.officialAverages[1].ueCode").value("UE1.1"))
			.andExpect(jsonPath("$.officialAverages[1].value").value(12.34))
			.andExpect(jsonPath("$.officialAverages[1].rank").value(7))
			// Les statistiques de promo décrivent d'autres personnes : jamais exportées.
			.andExpect(jsonPath("$.officialAverages[0].promoAvg").doesNotExist())
			.andExpect(jsonPath("$.officialAverages[0].promoCount").doesNotExist())
			.andExpect(jsonPath("$.lastSyncAt").doesNotExist())
			.andExpect(jsonPath("$.purgeOn").value("2099-08-20"));
	}

	@Test
	void lastSyncAtIsTheLastUsableRun() throws Exception {
		jdbc.sql("""
				insert into sync_run (trigger, status, started_at, finished_at)
				values ('SCHEDULED', 'SUCCESS', '2026-11-15T03:00:00Z', '2026-11-15T03:05:00Z'),
				       ('SCHEDULED', 'FAILED', '2026-11-15T09:00:00Z', '2026-11-15T09:01:00Z')""")
			.update();

		mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lastSyncAt").value("2026-11-15T03:05:00Z"));
	}

	@Test
	void noticeNamesSourceControllerAndPurgeDate() throws Exception {
		String notice = jsonString(mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString(), "notice");

		assertThat(notice).contains("ScoDoc")
			.contains("IUT Montpellier-Sète")
			.contains("Université de Montpellier")
			.contains("20 août 2099");
	}

	@Test
	void settingsWithoutRowGiveDefaultsAndExportCreatesNothing() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.settings.theme").value("system"))
			.andExpect(jsonPath("$.settings.notifyOnNewGrade").value(false));

		Integer rows = jdbc.sql("select count(*) from user_settings where user_id = :u")
			.param("u", b.userId())
			.query(Integer.class)
			.single();
		assertThat(rows).isZero();
	}

	@Test
	void studentWithoutEnrollmentGetsEmptyLists() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(c)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.profile.firstName").value("Chloé"))
			.andExpect(jsonPath("$.enrollments.length()").value(0))
			.andExpect(jsonPath("$.grades.length()").value(0))
			.andExpect(jsonPath("$.officialAverages.length()").value(0));
	}

	@Test
	void accountWithoutLinkedStudentGetsAccountOnlyExport() throws Exception {
		String body = mockMvc.perform(get("/api/me/export").with(asStudent(unlinked)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.account.role").value("ADMIN"))
			.andExpect(jsonPath("$.profile").doesNotExist())
			.andExpect(jsonPath("$.settings.theme").value("system"))
			.andExpect(jsonPath("$.enrollments.length()").value(0))
			.andExpect(jsonPath("$.grades.length()").value(0))
			.andExpect(jsonPath("$.officialAverages.length()").value(0))
			.andExpect(jsonPath("$.purgeOn").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(jsonString(body, "notice")).contains("Aucune fiche étudiant");
		// Aucune donnée d'étudiant, ni de A ni de B.
		assertThat(body).doesNotContain("Alice", "Bruno", "12.34", "13.37", a.studentId().toString());
	}

	@Test
	void flagOffGives404() throws Exception {
		when(featureFlags.isEnabled(FeatureFlag.GRADES_EXPORT)).thenReturn(false);

		mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		// Flag éteint : rien n'a été assemblé ni journalisé, pour un compte lié comme pour un compte sans étudiant.
		mockMvc.perform(get("/api/me/export").with(asStudent(unlinked))).andExpect(status().isNotFound());
		assertThat(auditRows("EXPORT")).isZero();
	}

	@Test
	void flagOnGives200WithAttachmentHeader() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
					"attachment; filename=\"evalio-export-2026-11-15.json\""))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/me/export")).andExpect(status().isUnauthorized());
		assertThat(auditRows("EXPORT")).isZero();
	}

	@Test
	void exportIsAudited() throws Exception {
		mockMvc.perform(get("/api/me/export").with(asStudent(a))).andExpect(status().isOk());

		Map<String, Object> row = jdbc.sql("select actor_user_id, action, target, details from audit_log")
			.query()
			.singleRow();
		assertThat(row.get("action")).isEqualTo("EXPORT");
		assertThat(row.get("actor_user_id")).isEqualTo(a.userId());
		assertThat(row.get("target")).isEqualTo("user:" + a.userId());
		// Sans contenu : ni détail, ni nom, ni note.
		assertThat(row.get("details")).isNull();
		assertThat(row.toString()).doesNotContain("Alice", "Aaa", "12.34");

		mockMvc.perform(get("/api/me/export").with(asStudent(a))).andExpect(status().isOk());
		assertThat(auditRows("EXPORT")).isEqualTo(2);
	}

	private int auditRows(String action) {
		return jdbc.sql("select count(*) from audit_log where action = :a")
			.param("a", action)
			.query(Integer.class)
			.single();
	}

	private static String jsonString(String json, String field) {
		return tools.jackson.databind.json.JsonMapper.builder().build().readTree(json).get(field).asString();
	}

}
