package fr.evalio.backend.features.auth.cas;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.features.auth.PrincipalTestController;
import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import fr.evalio.backend.features.user.Role;
import org.apereo.cas.client.authentication.AttributePrincipalImpl;
import org.apereo.cas.client.validation.AssertionImpl;
import org.apereo.cas.client.validation.TicketValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Premier login CAS de bout en bout (faux {@link TicketValidator} avec attributs, vraie base) : création du compte,
 * rattachement à l'étudiant ScoDoc, rôles, et droits sur {@code /api/me/**}.
 */
@Import({ TestcontainersConfiguration.class, PrincipalTestController.class })
@SpringBootTest(properties = {
		"evalio.cas.enabled=true",
		"evalio.cas.server-url=https://cas.example.org/cas",
		"evalio.cas.service-url=https://evalio.example.org/login/cas",
		"evalio.scodoc.dept=INFO",
		"evalio.security.admin-cas-uids=prof.admin, autre.admin"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class FirstLoginIT {

	private static final String NIP_CAMILLE = "22408751";

	private static final String MAIL_CAMILLE = "camille.martin@etu.umontpellier.fr";

	private static final AtomicInteger TICKETS = new AtomicInteger();

	@MockitoBean
	private TicketValidator ticketValidator;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private AppUserRepository users;

	private UUID year;

	private UUID semesterInfo;

	private UUID camille;

	@BeforeEach
	void seed() {
		jdbc.sql("delete from audit_log").update();
		jdbc.sql("delete from app_user").update();
		jdbc.sql("delete from academic_year").update();
		year = academicYear("2026-2027", "2099-08-20");
		semesterInfo = semester(year, 900001, "INFO");
		camille = student(year, 990001, NIP_CAMILLE, MAIL_CAMILLE, "Camille", "Martin", semesterInfo);
	}

	@Test
	void linkedStudentGets200OnMe(CapturedOutput output) throws Exception {
		MockHttpSession session = casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE, "mail", MAIL_CAMILLE));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(camille.toString()))
			.andExpect(jsonPath("$.roles[0]").value("ROLE_STUDENT"))
			.andExpect(jsonPath("$.roles.length()").value(1));

		AppUser user = users.findByCasUid("cmartin").orElseThrow();
		assertThat(user.getStudentId()).isEqualTo(camille);
		assertThat(user.getRole()).isEqualTo(Role.STUDENT);
		assertThat(user.getPreviousLoginAt()).isNull();
		assertThat(user.getCreatedAt()).isEqualTo(user.getLastLoginAt());

		// Ni cas_uid, ni NIP, ni e-mail, ni nom dans les logs.
		assertThat(output).doesNotContain("cmartin", NIP_CAMILLE, MAIL_CAMILLE, "Martin")
			.contains("casUidHash=" + LogHashes.shortSha256("cmartin"));
	}

	@Test
	void accountCreationAndLinkAreAuditedWithoutPersonalData() throws Exception {
		casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE, "mail", MAIL_CAMILLE));
		UUID userId = users.findByCasUid("cmartin").orElseThrow().getId();

		List<Map<String, Object>> rows = jdbc
			.sql("select actor_user_id, action, target, details::text as details from audit_log order by at, action")
			.query()
			.listOfRows();

		assertThat(rows).extracting(r -> r.get("action")).containsExactlyInAnyOrder("ACCOUNT_CREATED", "LINK");
		assertThat(rows).allSatisfy(r -> assertThat(r.get("actor_user_id")).isEqualTo(userId));
		assertThat(rows).filteredOn(r -> "LINK".equals(r.get("action")))
			.singleElement()
			.satisfies(r -> {
				assertThat(r.get("target")).isEqualTo("student:" + camille);
				assertThat((String) r.get("details")).contains("\"key\"").contains("NIP");
			});
		assertThat(rows.toString()).doesNotContain("cmartin", NIP_CAMILLE, MAIL_CAMILLE, "Camille", "Martin");
	}

	@Test
	void fallsBackToEmailWhenTheCasSendsNoNip() throws Exception {
		MockHttpSession session = casLogin("cmartin", Map.of("mail", "Camille.Martin@ETU.umontpellier.fr"));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(camille.toString()));
	}

	@Test
	void unlinkedUserGets403StudentNotFound() throws Exception {
		// Deux fiches avec le même e-mail : cas ambigu, aucun lien.
		student(year, 990010, "30000001", "jumeaux@etu.umontpellier.fr", "A", "Jumeau", semesterInfo);
		student(year, 990011, "30000002", "jumeaux@etu.umontpellier.fr", "B", "Jumeau", semesterInfo);

		MockHttpSession session = casLogin("jumeau", Map.of("mail", "jumeaux@etu.umontpellier.fr"));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		// Les flags restent accessibles à un utilisateur connecté sans étudiant.
		mockMvc.perform(get("/api/me/features").session(session)).andExpect(status().isOk());

		AppUser user = users.findByCasUid("jumeau").orElseThrow();
		assertThat(user.getStudentId()).isNull();
		assertThat(auditActions()).containsExactly("ACCOUNT_CREATED");
	}

	@Test
	void unknownNipDoesNotFallBackToEmail() throws Exception {
		MockHttpSession session = casLogin("cmartin", Map.of("supannEtuId", "99999999", "mail", MAIL_CAMILLE));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	@Test
	void sameNipInAnotherDepartmentIsIgnored() throws Exception {
		// Même NIP dans un département non synchronisé : ne crée ni lien vers cette fiche ni ambiguïté.
		UUID semesterGea = semester(year, 900099, "GEA");
		student(year, 990099, NIP_CAMILLE, "autre@etu.umontpellier.fr", "Autre", "Personne", semesterGea);

		MockHttpSession session = casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(camille.toString()));
	}

	@Test
	void studentOfAYearPastItsPurgeDateIsNotLinkable() throws Exception {
		UUID oldYear = academicYear("2019-2020", "2020-08-20");
		UUID oldSemester = semester(oldYear, 800001, "INFO");
		student(oldYear, 880001, "40000001", "ancien@etu.umontpellier.fr", "Ancien", "Etudiant", oldSemester);

		MockHttpSession session = casLogin("ancien", Map.of("supannEtuId", "40000001"));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	@Test
	void adminUidGetsAdminRole() throws Exception {
		MockHttpSession admin = casLogin("prof.admin", Map.of());

		mockMvc.perform(get("/api/admin/test-ping").session(admin)).andExpect(status().isOk());
		mockMvc.perform(get(PrincipalTestController.PATH).session(admin))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		assertThat(users.findByCasUid("prof.admin").orElseThrow().getRole()).isEqualTo(Role.ADMIN);

		MockHttpSession student = casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE));
		mockMvc.perform(get("/api/admin/test-ping").session(student))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void adminLinkedToAStudentGetsBothRoles() throws Exception {
		MockHttpSession session = casLogin("autre.admin", Map.of("supannEtuId", NIP_CAMILLE));

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles").value(containsInAnyOrder("ROLE_STUDENT", "ROLE_ADMIN")));
		mockMvc.perform(get("/api/admin/test-ping").session(session)).andExpect(status().isOk());
		AppUser user = users.findByCasUid("autre.admin").orElseThrow();
		assertThat(user.getRole()).isEqualTo(Role.ADMIN);
		assertThat(user.getStudentId()).isEqualTo(camille);
	}

	@Test
	void secondLoginKeepsLinkAndUpdatesPreviousLoginAt() throws Exception {
		casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE));
		AppUser first = users.findByCasUid("cmartin").orElseThrow();
		Instant firstLogin = first.getLastLoginAt();

		// Au second login le CAS ne renvoie plus d'attribut : le lien existant n'est ni recalculé ni perdu.
		MockHttpSession session = casLogin("cmartin", Map.of());

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(camille.toString()));
		AppUser second = users.findByCasUid("cmartin").orElseThrow();
		assertThat(second.getId()).isEqualTo(first.getId());
		assertThat(second.getStudentId()).isEqualTo(camille);
		assertThat(second.getPreviousLoginAt()).isEqualTo(firstLogin);
		assertThat(second.getLastLoginAt()).isAfterOrEqualTo(firstLogin);
		assertThat(second.getCreatedAt()).isEqualTo(first.getCreatedAt());
		assertThat(auditActions()).containsExactlyInAnyOrder("ACCOUNT_CREATED", "LINK");
	}

	@Test
	void linkIsRetriedAtNextLoginOnceTheStudentIsSynced() throws Exception {
		MockHttpSession before = casLogin("nouveau", Map.of("supannEtuId", "50000001"));
		mockMvc.perform(get(PrincipalTestController.PATH).session(before)).andExpect(status().isForbidden());

		UUID synced = student(year, 990050, "50000001", "nouveau@etu.umontpellier.fr", "Nouveau", "Venu",
				semesterInfo);
		MockHttpSession after = casLogin("nouveau", Map.of("supannEtuId", "50000001"));

		mockMvc.perform(get(PrincipalTestController.PATH).session(after))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(synced.toString()));
	}

	@Test
	void studentAlreadyLinkedToAnotherAccountIsNeverTakenOver() throws Exception {
		casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE));

		MockHttpSession intruder = casLogin("usurpateur", Map.of("mail", MAIL_CAMILLE));

		mockMvc.perform(get(PrincipalTestController.PATH).session(intruder))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		assertThat(users.findByCasUid("usurpateur").orElseThrow().getStudentId()).isNull();
		assertThat(users.findByCasUid("cmartin").orElseThrow().getStudentId()).isEqualTo(camille);
	}

	@Test
	void deletedAccountGets401OnNextRequest() throws Exception {
		MockHttpSession session = casLogin("cmartin", Map.of("supannEtuId", NIP_CAMILLE));
		mockMvc.perform(get(PrincipalTestController.PATH).session(session)).andExpect(status().isOk());

		// Purge annuelle : la suppression de l'année supprime l'étudiant puis, en cascade, le compte.
		jdbc.sql("delete from academic_year where id = :id").param("id", year).update();

		mockMvc.perform(get(PrincipalTestController.PATH).session(session))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		assertThat(session.isInvalid()).isTrue();
	}

	private List<String> auditActions() {
		return jdbc.sql("select action from audit_log").query(String.class).list();
	}

	/** Login CAS complet : redirection vers le CAS puis retour avec un ticket validé par le faux validateur. */
	private MockHttpSession casLogin(String casUid, Map<String, Object> attributes) throws Exception {
		String ticket = "ST-" + TICKETS.incrementAndGet() + "-Zmlyc3QtbG9naW4";
		when(ticketValidator.validate(eq(ticket), anyString()))
			.thenReturn(new AssertionImpl(new AttributePrincipalImpl(casUid, attributes)));
		MockHttpSession session = (MockHttpSession) mockMvc.perform(get("/api/auth/cas/login"))
			.andExpect(status().isFound())
			.andReturn()
			.getRequest()
			.getSession(false);
		assertThat(session).isNotNull();
		mockMvc.perform(get(CasLoginConfigurer.CALLBACK_PATH).queryParam("ticket", ticket).session(session))
			.andExpect(status().isFound());
		return session;
	}

	private UUID academicYear(String label, String purgeOn) {
		String start = label.substring(0, 4) + "-09-01";
		String end = label.substring(5) + "-08-31";
		return jdbc.sql("""
				insert into academic_year (label, start_date, end_date, purge_on)
				values (:label, cast(:start as date), cast(:end as date), cast(:purge as date)) returning id
				""")
			.param("label", label)
			.param("start", start)
			.param("end", end)
			.param("purge", purgeOn)
			.query(UUID.class)
			.single();
	}

	private UUID semester(UUID yearId, long formsemestreId, String dept) {
		return jdbc.sql("""
				insert into semester (scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date,
				                      dept_acronym)
				values (:fs, :year, 'S1', 'Semestre 1', date '2026-09-01', date '2027-01-31', :dept) returning id
				""")
			.param("fs", formsemestreId)
			.param("year", yearId)
			.param("dept", dept)
			.query(UUID.class)
			.single();
	}

	private UUID student(UUID yearId, long etudid, String nip, String email, String firstName, String lastName,
			UUID semesterId) {
		UUID id = jdbc.sql("""
				insert into student (scodoc_etudid, nip, email, first_name, last_name, academic_year_id, last_synced_at)
				values (:etudid, :nip, :email, :first, :last, :year, now()) returning id
				""")
			.param("etudid", etudid)
			.param("nip", nip)
			.param("email", email)
			.param("first", firstName)
			.param("last", lastName)
			.param("year", yearId)
			.query(UUID.class)
			.single();
		jdbc.sql("insert into enrollment (student_id, semester_id, group_label, state) values (:s, :sem, 'G1', 'I')")
			.param("s", id)
			.param("sem", semesterId)
			.update();
		return id;
	}

}
