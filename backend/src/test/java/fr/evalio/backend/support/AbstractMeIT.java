package fr.evalio.backend.support;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * Base des tests d'intégration des routes {@code /api/me/**} (issues 20 à 28) : vraie base PostgreSQL
 * (Testcontainers), application complète avec sa vraie configuration de sécurité, {@link MockMvc}, horloge figée et
 * jeu de données A/B recréé avant chaque test.
 *
 * <h2>Utilisation</h2>
 *
 * <pre>{@code
 * class MeModulesIT extends AbstractMeIT {
 *
 *     @Test
 *     void listReturnsOnlyMyModules() throws Exception {
 *         mockMvc.perform(get("/api/me/ressources").param("semesterId", semesterShared.toString()).with(asStudent(a)))
 *             .andExpect(status().isOk());
 *         // B voit le même semestre, A ne voit pas semesterOnlyB : GET sur semesterOnlyB avec asStudent(a) -> 404
 *     }
 * }
 * }</pre>
 *
 * <p>
 * Une sous-classe n'a besoin d'aucune annotation : tout est porté par cette classe, donc <strong>toutes les sous-classes
 * partagent le même contexte Spring et le même conteneur PostgreSQL</strong> (cache de contexte de Spring). N'ajoute
 * donc pas de {@code @MockitoBean}, {@code @TestPropertySource} ni {@code @Import} sans raison : chacun crée un
 * nouveau contexte (voir {@code MeModulesIT} de l'issue 21 pour le seuil de promo, qui en a besoin). La base est
 * partagée entre classes : ne jamais compter sur son contenu avant {@link #seedDataset()}.
 *
 * <h2>Ce que la classe fournit</h2>
 * <ul>
 * <li>{@link #mockMvc}, {@link #jdbc} (injectés) ;</li>
 * <li>l'horloge : {@link Clock} {@code @Primary} figée au {@link #NOW} (15 novembre 2026, Paris) : tout code qui
 * injecte {@code Clock} la voit, {@link #TODAY} est « aujourd'hui » ;</li>
 * <li>le jeu de données (voir ci-dessous), recréé à <strong>chaque</strong> test ({@code @BeforeEach}, après effacement
 * de la base : {@link #resetDatabase()}). Une sous-classe qui a besoin de données en plus déclare son propre
 * {@code @BeforeEach} (exécuté après celui-ci) et utilise les helpers {@code insert*} / {@link #enroll} (année,
 * semestre, comptes, mais aussi {@link #insertUe}, {@link #insertModule}, {@link #setModuleCoefficient},
 * {@link #insertEvaluation}, {@link #insertGrade}, {@link #insertModuleAverage}, {@link #insertUeAverage} et
 * {@link #insertModuleInUeAverage} pour le catalogue, les notes et les moyennes officielles) ;</li>
 * <li>l'authentification : {@link #asStudent(Account)} à passer à {@code .with(...)} (équivalent de
 * {@code authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities))}) ; sans
 * {@code .with(...)} la requête est anonyme (401).</li>
 * </ul>
 *
 * <h2>Jeu de données</h2>
 * Année {@code 2026-2027} ({@link #year}), trois étudiants liés chacun à un compte {@code app_user} (nécessaire :
 * {@code AccountStillValidFilter} relit le compte à chaque requête) et un compte administrateur sans étudiant :
 * <ul>
 * <li>{@link #a} : inscrit à {@link #semesterShared} (S1, 2026-09-01 au 2027-01-31, <em>contient {@link #TODAY}</em>) et
 * {@link #semesterOnlyA} (S2, 2027-02-01 au 2027-06-30) ;</li>
 * <li>{@link #b} : inscrit à {@link #semesterShared} et {@link #semesterOnlyB} (S3, mêmes dates que S1, autre
 * code) ;</li>
 * <li>{@link #c} : étudiant lié mais sans aucune inscription ;</li>
 * <li>{@link #semesterNobody} : semestre sans inscrit (cas « semestre existant mais non suivi ») ;</li>
 * <li>{@link #unlinked} : compte sans étudiant lié (admin) : {@code asStudent(unlinked)} donne 403
 * {@code STUDENT_NOT_FOUND}.</li>
 * </ul>
 * Les semestres sont insérés dans le désordre (S2 avant S1) pour que les tests de tri soient significatifs. Aucune
 * donnée personnelle réelle : noms et NIP sont fictifs.
 */
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, AbstractMeIT.FixedClockConfiguration.class })
public abstract class AbstractMeIT {

	/** Instant figé de l'horloge de test : 2026-11-15 11:00 à Paris. */
	public static final Instant NOW = Instant.parse("2026-11-15T10:00:00Z");

	/** « Aujourd'hui » pour l'application, dans le fuseau {@link TimeConfig#PARIS_ZONE}. */
	public static final LocalDate TODAY = LocalDate.of(2026, 11, 15);

	private static final AtomicLong SEQUENCE = new AtomicLong(910_000);

	@Autowired
	protected MockMvc mockMvc;

	@Autowired
	protected JdbcClient jdbc;

	protected UUID year;

	protected UUID semesterShared;

	protected UUID semesterOnlyA;

	protected UUID semesterOnlyB;

	protected UUID semesterNobody;

	protected Account a;

	protected Account b;

	protected Account c;

	protected Account unlinked;

	/** Horloge figée {@code @Primary} : remplace {@code TimeConfig#clock} pour tous les beans du contexte. */
	@TestConfiguration(proxyBeanMethods = false)
	public static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(NOW, TimeConfig.PARIS_ZONE);
		}

	}

	/**
	 * Un compte de test : son id, l'étudiant lié ({@code null} pour {@link #unlinked}) et le principal à authentifier.
	 */
	public record Account(UUID userId, UUID studentId, EvalioPrincipal principal) {
	}

	@BeforeEach
	void seedDataset() {
		resetDatabase();
		year = insertAcademicYear("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31));
		// Insérés dans le désordre : S2 avant S1.
		semesterOnlyA = insertSemester(year, "S2", "Semestre 2", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 6, 30));
		semesterShared = insertSemester(year, "S1", "Semestre 1", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));
		semesterOnlyB = insertSemester(year, "S3", "Semestre 3", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));
		semesterNobody = insertSemester(year, "S5", "Semestre 5", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));
		a = insertStudentAccount(year, "Alice", "Aaa");
		b = insertStudentAccount(year, "Bruno", "Bbb");
		c = insertStudentAccount(year, "Chloé", "Ccc");
		unlinked = insertAdminAccount();
		enroll(a, semesterShared, "G1");
		enroll(a, semesterOnlyA, "G1");
		enroll(b, semesterShared, "G2");
		enroll(b, semesterOnlyB, "G2");
	}

	/**
	 * Efface toutes les données (la base du conteneur est partagée par les classes de test) : les comptes, puis les
	 * années, dont la suppression cascade vers semestres, étudiants, inscriptions, notes, moyennes…
	 */
	protected void resetDatabase() {
		jdbc.sql("delete from audit_log").update();
		jdbc.sql("delete from sync_run").update();
		jdbc.sql("delete from app_user").update();
		jdbc.sql("delete from academic_year").update();
	}

	/**
	 * Authentifie la requête comme ce compte (principal rangé dans le contexte de sécurité, sans passer par le login
	 * CAS) : {@code mockMvc.perform(get(...).with(asStudent(a)))}.
	 */
	protected static RequestPostProcessor asStudent(Account account) {
		EvalioPrincipal principal = account.principal();
		return authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
				principal.getAuthorities()));
	}

	/** Inscrit l'étudiant du compte ({@code state = 'I'}). */
	protected void enroll(Account account, UUID semester, String group) {
		enroll(account, semester, group, "I");
	}

	/** Comme {@link #enroll(Account, UUID, String)} avec un état ScoDoc ({@code I}, {@code D} ou {@code DEF}). */
	protected void enroll(Account account, UUID semester, String group, String state) {
		jdbc.sql("insert into enrollment (student_id, semester_id, group_label, state) values (:s, :sem, :g, :st)")
			.param("s", account.studentId())
			.param("sem", semester)
			.param("g", group)
			.param("st", state)
			.update();
	}

	protected UUID insertAcademicYear(String label, LocalDate start, LocalDate end) {
		return jdbc.sql("""
				insert into academic_year (label, start_date, end_date, purge_on)
				values (:label, :start, :end, date '2099-08-20') returning id""")
			.param("label", label)
			.param("start", start)
			.param("end", end)
			.query(UUID.class)
			.single();
	}

	protected UUID insertSemester(UUID academicYear, String code, String label, LocalDate start, LocalDate end) {
		return jdbc.sql("""
				insert into semester (scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date,
				                      dept_acronym)
				values (:fid, :year, :code, :label, :start, :end, 'INFO') returning id""")
			.param("fid", SEQUENCE.incrementAndGet())
			.param("year", academicYear)
			.param("code", code)
			.param("label", label)
			.param("start", start)
			.param("end", end)
			.query(UUID.class)
			.single();
	}

	/** Étudiant fictif (identité jetable) et son compte {@code STUDENT} lié ; renvoie le compte à authentifier. */
	protected Account insertStudentAccount(UUID academicYear, String firstName, String lastName) {
		long n = SEQUENCE.incrementAndGet();
		UUID studentId = jdbc.sql("""
				insert into student (scodoc_etudid, nip, email, first_name, last_name, academic_year_id, last_synced_at)
				values (:etudid, :nip, :email, :first, :last, :year, now()) returning id""")
			.param("etudid", n)
			.param("nip", "T" + n)
			.param("email", "t" + n + "@etu.test.invalid")
			.param("first", firstName)
			.param("last", lastName)
			.param("year", academicYear)
			.query(UUID.class)
			.single();
		UUID userId = insertUser("cas-t" + n, studentId, "STUDENT");
		return new Account(userId, studentId, EvalioPrincipal.of(userId, studentId, "test" + n, false));
	}

	/** Compte administrateur sans étudiant lié. */
	protected Account insertAdminAccount() {
		long n = SEQUENCE.incrementAndGet();
		UUID userId = insertUser("cas-t" + n, null, "ADMIN");
		return new Account(userId, null, EvalioPrincipal.of(userId, null, "test" + n, true));
	}

	protected UUID insertUe(UUID semester, String code, String title, int position) {
		return jdbc.sql("""
				insert into ue (semester_id, scodoc_ue_id, code, title, ects, position)
				values (:sem, :id, :code, :title, 5, :pos) returning id""")
			.param("sem", semester)
			.param("id", SEQUENCE.incrementAndGet())
			.param("code", code)
			.param("title", title)
			.param("pos", position)
			.query(UUID.class)
			.single();
	}

	/** {@code kind} : {@code RESSOURCE} ou {@code SAE}. */
	protected UUID insertModule(UUID semester, String code, String title, String kind, int position) {
		return jdbc.sql("""
				insert into module (semester_id, scodoc_moduleimpl_id, code, title, kind, position)
				values (:sem, :id, :code, :title, :kind, :pos) returning id""")
			.param("sem", semester)
			.param("id", SEQUENCE.incrementAndGet())
			.param("code", code)
			.param("title", title)
			.param("kind", kind)
			.param("pos", position)
			.query(UUID.class)
			.single();
	}

	/** Coefficient du module dans l'UE ({@code module_ue_coefficient}). */
	protected void setModuleCoefficient(UUID module, UUID ue, String coefficient) {
		jdbc.sql("insert into module_ue_coefficient (module_id, ue_id, coefficient) values (:m, :u, :c)")
			.param("m", module)
			.param("u", ue)
			.param("c", new BigDecimal(coefficient))
			.update();
	}

	/** {@code type} : {@code TP}, {@code DS}, {@code Projet}, {@code Soutenance} ou {@code AUTRE} ; date facultative. */
	protected UUID insertEvaluation(UUID module, String title, String type, LocalDate date, String coefficient) {
		return jdbc.sql("""
				insert into evaluation (scodoc_evaluation_id, module_id, title, type, scodoc_type, eval_date, coefficient)
				values (:id, :module, :title, :type, 0, :date, :coef) returning id""")
			.param("id", SEQUENCE.incrementAndGet())
			.param("module", module)
			.param("title", title)
			.param("type", type)
			.param("date", date)
			.param("coef", new BigDecimal(coefficient))
			.query(UUID.class)
			.single();
	}

	/**
	 * Note de l'étudiant du compte. {@code status} : {@code NOTE}, {@code ABS}, {@code ABJ}, {@code DISP} ou
	 * {@code ATT} ; {@code score} {@code null} sauf pour NOTE (et facultatif pour ABS) ; barème 20.
	 */
	protected void insertGrade(Account account, UUID evaluation, String status, String score, Instant firstSeenAt) {
		jdbc.sql("""
				insert into grade (student_id, evaluation_id, status, score, max_score, first_seen_at, updated_at)
				values (:s, :e, :status, :score, 20, :seen, :seen)""")
			.param("s", account.studentId())
			.param("e", evaluation)
			.param("status", status)
			.param("score", score == null ? null : new BigDecimal(score))
			.param("seen", Timestamp.from(firstSeenAt))
			.update();
	}

	/**
	 * Moyenne officielle de module ({@code scope = MODULE}) de l'étudiant du compte, avec les statistiques de promo
	 * publiées par ScoDoc ({@code promoAvg} et {@code promoCount} {@code null} si ScoDoc ne les publie pas).
	 */
	protected void insertModuleAverage(Account account, UUID semester, UUID module, String value, String promoAvg,
			Integer promoCount) {
		jdbc.sql("""
				insert into official_average (student_id, semester_id, scope, module_id, value, promo_avg, promo_count)
				values (:s, :sem, 'MODULE', :m, :value, :pavg, :pcount)""")
			.param("s", account.studentId())
			.param("sem", semester)
			.param("m", module)
			.param("value", new BigDecimal(value))
			.param("pavg", promoAvg == null ? null : new BigDecimal(promoAvg))
			.param("pcount", promoCount)
			.update();
	}

	/** Moyenne officielle d'UE ({@code scope = UE}) de l'étudiant du compte, sans statistiques de promo. */
	protected void insertUeAverage(Account account, UUID semester, UUID ue, String value) {
		jdbc.sql("""
				insert into official_average (student_id, semester_id, scope, ue_id, value)
				values (:s, :sem, 'UE', :u, :value)""")
			.param("s", account.studentId())
			.param("sem", semester)
			.param("u", ue)
			.param("value", new BigDecimal(value))
			.update();
	}

	/**
	 * Moyenne officielle d'un module dans une UE ({@code scope = MODULE_IN_UE}) de l'étudiant du compte : celle qui
	 * entre dans la moyenne de l'UE.
	 */
	protected void insertModuleInUeAverage(Account account, UUID semester, UUID ue, UUID module, String value) {
		jdbc.sql("""
				insert into official_average (student_id, semester_id, scope, ue_id, module_id, value)
				values (:s, :sem, 'MODULE_IN_UE', :u, :m, :value)""")
			.param("s", account.studentId())
			.param("sem", semester)
			.param("u", ue)
			.param("m", module)
			.param("value", new BigDecimal(value))
			.update();
	}

	/** Date de la connexion précédente du compte ({@code app_user.previous_login_at}) ; {@code null} = première. */
	protected void setPreviousLogin(Account account, Instant previousLoginAt) {
		jdbc.sql("update app_user set previous_login_at = :at where id = :id")
			.param("at", previousLoginAt == null ? null : Timestamp.from(previousLoginAt))
			.param("id", account.userId())
			.update();
	}

	private UUID insertUser(String casUid, UUID studentId, String role) {
		return jdbc.sql("""
				insert into app_user (cas_uid, student_id, role, last_login_at)
				values (:uid, :student, :role, now()) returning id""")
			.param("uid", casUid)
			.param("student", studentId)
			.param("role", role)
			.query(UUID.class)
			.single();
	}

}
