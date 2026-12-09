package fr.evalio.backend.features.retention;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.sync.GradesSource;
import fr.evalio.backend.features.sync.SyncReport;
import fr.evalio.backend.features.sync.SyncService;
import fr.evalio.backend.features.sync.SyncStatus;
import fr.evalio.backend.features.sync.SyncTrigger;
import fr.evalio.backend.features.sync.source.SourceSemester;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purge RGPD de bout en bout sur PostgreSQL (Testcontainers), le 20 août 2027 à 3 h (Paris).
 *
 * <p>
 * Trois années en base : 2025-2026 (date de purge 2026-08-20, due), 2026-2027 (2027-08-20, due ce jour) et
 * 2027-2028 (2028-08-20, ouverte). Chaque année a 1 semestre, 2 UE, 2 modules, 2 évaluations, 3 coefficients,
 * 3 poids, 2 étudiants (4 notes, 4 moyennes, 2 inscriptions) et un compte lié avec ses préférences. Deux étudiants
 * « à cheval » vérifient la cascade réelle : {@code xB} (étudiant de 2026-2027, inscrit à un semestre de 2027-2028 :
 * supprimé avec son année, donc son inscription, sa note et sa moyenne dans 2027-2028 aussi) et {@code yC} (étudiant de
 * 2027-2028, inscrit à un semestre de 2026-2027 : il reste, mais sa note et sa moyenne dans 2026-2027 partent).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class RetentionIT {

	private static final String A = "2025-2026";

	private static final String B = "2026-2027";

	private static final String C = "2027-2028";

	/** Le 20 août 2027, 3 h à Paris : jour de la purge de 2026-2027. */
	@TestConfiguration(proxyBeanMethods = false)
	static class PurgeDayClock {

		@Bean
		@Primary
		Clock testClock() {
			return Clock.fixed(Instant.parse("2027-08-20T01:00:00Z"), ZoneId.of("Europe/Paris"));
		}

	}

	@Autowired
	private RetentionService retentionService;

	@Autowired
	private SyncService syncService;

	@MockitoSpyBean
	private RetentionRepository retention;

	@MockitoSpyBean
	private GradesSource source;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private MockMvc mockMvc;

	private final AtomicLong ids = new AtomicLong(1_000_000);

	/** Valeurs personnelles semées : elles ne doivent apparaître ni dans l'audit ni dans les logs. */
	private final List<String> pii = new ArrayList<>();

	private Year a;

	private Year b;

	private Year c;

	private UUID adminId;

	@BeforeEach
	void seed() {
		jdbc.sql("""
				truncate table audit_log, sync_run, user_settings, app_user, official_average, grade, enrollment,
				  student, evaluation_ue_weight, evaluation, module_ue_coefficient, module, ue, semester,
				  academic_year cascade""")
			.update();
		pii.clear();
		a = seedYear(A, 2025);
		b = seedYear(B, 2026);
		c = seedYear(C, 2027);

		// étudiants à cheval entre 2026-2027 et 2027-2028
		UUID xB = seedStudent(b.yearId, "xB");
		enroll(xB, c.semesterId);
		grade(xB, c.evalIds.get(0));
		average(xB, c.semesterId, "SEMESTER", null);
		UUID yC = seedStudent(c.yearId, "yC");
		enroll(yC, b.semesterId);
		grade(yC, b.evalIds.get(0));
		average(yC, b.semesterId, "SEMESTER", null);

		// comptes sans étudiant
		adminId = account("admin.actif", "ADMIN", null, "2027-08-10T08:00:00Z");
		account("admin.inactif", "ADMIN", null, "2026-06-01T08:00:00Z"); // inactif depuis plus d'un an au 20/08/2027
		account("compte.tres.ancien", "STUDENT", null, "2025-01-15T08:00:00Z"); // inactif depuis plus d'un an en 2026
		account("compte.recent", "STUDENT", null, "2027-05-01T08:00:00Z");

		// journaux : avant la purge de 2026 (A), entre les deux, et après la purge de 2027
		insertSyncRun("2026-03-01T10:00:00Z");
		insertSyncRun("2026-10-01T10:00:00Z");
		insertSyncRun("2027-08-20T00:30:00Z");
		insertAudit("2026-03-01T10:00:00Z");
		insertAudit("2026-10-01T10:00:00Z");
		insertAudit("2027-08-20T00:30:00Z");
	}

	// --- les six tests de l'issue ------------------------------------------------------------------------------------

	@Test
	void purgesOnlyClosedYear() {
		List<PurgeReport> reports = retentionService.purgeAllDue();

		assertThat(reports).extracting(PurgeReport::academicYear).containsExactly(A, B);
		assertThat(reports).allSatisfy(report -> assertThat(report.dryRun()).isFalse());
		assertThat(reports.get(0).deleted()).containsExactlyEntriesOf(expected(4, 4, 2, 3, 2, 3, 2, 2, 1, 2, 2, 1, 1,
				1, 1, 1));
		assertThat(reports.get(1).deleted()).containsExactlyEntriesOf(expected(6, 6, 4, 3, 2, 3, 2, 2, 1, 3, 2, 1, 1,
				1, 1, 1));

		// 2027-2028 (ouverte) : intacte, hors les lignes d'xB qui partent avec son étudiant de 2026-2027
		assertThat(tableCounts()).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
				Map.entry("academic_year", 1L), Map.entry("semester", 1L), Map.entry("ue", 2L),
				Map.entry("module", 2L), Map.entry("module_ue_coefficient", 3L), Map.entry("evaluation", 2L),
				Map.entry("evaluation_ue_weight", 3L), Map.entry("student", 3L), Map.entry("enrollment", 2L),
				Map.entry("grade", 4L), Map.entry("official_average", 4L),
				// compte lié de 2027-2028, admin actif, compte récent
				Map.entry("app_user", 3L), Map.entry("user_settings", 3L),
				// journaux postérieurs à la purge + 2 lignes PURGE
				Map.entry("sync_run", 1L), Map.entry("audit_log", 3L)));
		assertThat(rowsOfYear(c)).isEqualTo(Map.of("semester", 1L, "student", 2L));
		assertThat(jdbc.sql("select count(*) from academic_year where label = :l").param("l", C).query(Long.class)
			.single()).isEqualTo(1L);
		assertNoRowOfYear(a);
		assertNoRowOfYear(b);
		// les comptes sans étudiant actifs survivent
		assertThat(casUids()).contains("admin.actif", "compte.recent").doesNotContain("admin.inactif",
				"compte.tres.ancien");
	}

	@Test
	void dryRunCountsButDeletesNothing() {
		Map<String, Long> before = tableCounts();

		PurgeReport report = retentionService.purge(B, true, adminId);

		assertThat(report.dryRun()).isTrue();
		assertThat(report.academicYear()).isEqualTo(B);
		assertThat(report.deleted()).containsExactlyEntriesOf(expected(6, 6, 4, 3, 2, 3, 2, 2, 1, 3, 3, 1, 2, 1, 2, 2));
		Map<String, Long> after = tableCounts();
		// seule la ligne d'audit du dry-run est ajoutée
		before.merge("audit_log", 1L, Long::sum);
		assertThat(after).isEqualTo(before);
		assertThat(retention.count(b.yearId, OffsetDateTime.parse("2027-08-19T22:00:00Z"),
				OffsetDateTime.parse("2026-08-19T22:00:00Z")))
			.isEqualTo(report.deleted());
		verify(retention, never()).deleteAcademicYear(any());
	}

	@Test
	void openYearGives409() {
		Map<String, Long> before = tableCounts();

		assertThatThrownBy(() -> retentionService.purge(C, false, adminId)).isInstanceOf(ConflictException.class)
			.hasMessageContaining("2028-08-20");
		assertThatThrownBy(() -> retentionService.purge(C, true, adminId)).isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> retentionService.purge("2099-2100", false, adminId))
			.isInstanceOf(NotFoundException.class);

		// rien supprimé, rien journalisé
		assertThat(tableCounts()).isEqualTo(before);
	}

	@Test
	void purgeIsIdempotent() {
		retentionService.purgeAllDue();
		Map<String, Long> afterFirst = tableCounts();

		assertThat(retentionService.purgeAllDue()).isEmpty();

		assertThat(tableCounts()).isEqualTo(afterFirst);
		// une année purgée n'existe plus : la purge manuelle répond 404 au lieu de recommencer
		assertThatThrownBy(() -> retentionService.purge(B, false, adminId)).isInstanceOf(NotFoundException.class);
		assertThat(tableCounts()).isEqualTo(afterFirst);
	}

	@Test
	void syncIgnoresPurgedYear() {
		retentionService.purgeAllDue();
		Map<String, Long> before = tableCounts();

		// la source mock ne contient que des semestres 2026-2027
		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(report.skippedSemesters()).isEqualTo(2);
		assertThat(report.semesters()).isZero();
		assertThat(report.students()).isZero();
		verify(source, never()).programme(any());
		verify(source, never()).bulletin(any(), any());
		assertThat(jdbc.sql("select count(*) from academic_year where label = :l").param("l", B).query(Long.class)
			.single()).isZero();
		Map<String, Long> after = tableCounts();
		assertThat(after.get("sync_run")).isEqualTo(before.get("sync_run") + 1);
		after.put("sync_run", before.get("sync_run"));
		assertThat(after).isEqualTo(before);
	}

	@Test
	void purgeIsAuditedWithoutPii(CapturedOutput output) {
		retentionService.purge(B, true, adminId);
		retentionService.purge(B, false, adminId);

		List<Map<String, Object>> rows = jdbc
			.sql("select actor_user_id, action, target, details::text as details from audit_log where action = 'PURGE'"
					+ " order by details::text")
			.query()
			.listOfRows();
		assertThat(rows).hasSize(2);
		assertThat(rows).allSatisfy(row -> {
			assertThat(row.get("actor_user_id")).isEqualTo(adminId);
			assertThat(row.get("target")).isEqualTo("academic_year:" + B);
		});
		// jsonb range les clés par longueur puis ordre alphabétique : « dryRun: false » avant « dryRun: true »
		assertThat(rows.get(0).get("details").toString()).contains("\"dryRun\": false", "\"grade\": 6",
				"\"student\": 3", "\"app_user_unlinked\": 2");
		assertThat(rows.get(1).get("details").toString()).contains("\"dryRun\": true", "\"origin\": \"MANUAL\"");

		// ni dans l'audit, ni dans les logs : aucune valeur personnelle
		String audit = rows.toString();
		assertThat(pii).isNotEmpty().allSatisfy(value -> {
			assertThat(audit).doesNotContain(value);
			assertThat(output.getAll()).doesNotContain(value);
		});
		assertThat(output.getAll()).contains("Purge RGPD de l'année " + B).contains("grade=6");
	}

	// --- exactitude, atomicité, cohabitation --------------------------------------------------------------------------

	@Test
	void realPurgeDeletesExactlyWhatDryRunCounted() {
		PurgeReport dryRun = retentionService.purge(B, true, adminId);
		Map<String, Long> before = tableCounts();

		PurgeReport real = retentionService.purge(B, false, adminId);

		assertThat(real.dryRun()).isFalse();
		assertThat(real.deleted()).isEqualTo(dryRun.deleted());
		Map<String, Long> after = tableCounts();
		after.merge("audit_log", -1L, Long::sum); // la ligne PURGE ajoutée par la purge réelle
		Map<String, Long> diff = new LinkedHashMap<>();
		before.forEach((table, rows) -> diff.put(table, rows - after.get(table)));
		// table par table : la différence réelle avant/après est exactement le compteur (app_user = liés + sans étudiant)
		for (String table : RetentionRepository.PURGED_TABLES) {
			long counted = real.deleted().get(table);
			if (table.equals("app_user")) {
				counted += real.deleted().get(RetentionRepository.APP_USER_UNLINKED);
			}
			assertThat(diff.get(table)).as(table).isEqualTo(counted);
		}
		assertNoRowOfYear(b);
		// l'année précédente (A, aussi due) n'a pas été touchée par la purge de B, ni l'année ouverte
		assertThat(rowsOfYear(a)).isEqualTo(Map.of("semester", 1L, "student", 2L));
	}

	@Test
	void singleTransactionRollsBackEverythingOnFailure() {
		Map<String, Long> before = tableCounts();
		doThrow(new IllegalStateException("panne")).when(retention).deleteAuditLogBefore(any());

		// (@Repository traduit l'exception en DataAccessException : on ne vérifie que le message)
		assertThatThrownBy(() -> retentionService.purge(B, false, adminId)).hasMessageContaining("panne");

		// l'année, ses cascades et les suppressions déjà faites sont annulées : aucune purge à moitié
		assertThat(tableCounts()).isEqualTo(before);
	}

	@Test
	void purgeAllDueUsesOneTransactionPerYearAndKeepsGoingAfterAFailure() {
		// la 1re année (A) échoue au dernier delete : annulée seule ; B est purgée quand même
		doThrow(new IllegalStateException("panne")).doCallRealMethod().when(retention).deleteAuditLogBefore(any());

		assertThatThrownBy(() -> retentionService.purgeAllDue()).hasMessageContaining("panne");

		assertThat(rowsOfYear(a)).isEqualTo(Map.of("semester", 1L, "student", 2L));
		assertNoRowOfYear(b);
		assertThat(jdbc.sql("select count(*) from academic_year").query(Long.class).single()).isEqualTo(2L);
	}

	@Test
	void realPurgeIsRefusedWhileASyncIsRunning() {
		// run démarré 10 minutes avant « maintenant » (horloge figée), non terminé : il tient le verrou
		jdbc.sql("insert into sync_run (trigger, status, started_at) values ('MANUAL', 'RUNNING', :at)")
			.param("at", OffsetDateTime.parse("2027-08-20T00:50:00Z"))
			.update();
		Map<String, Long> before = tableCounts();

		assertThatThrownBy(() -> retentionService.purge(B, false, adminId)).isInstanceOfSatisfying(
				ConflictException.class, ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.SYNC_RUNNING));
		assertThatThrownBy(() -> retentionService.purgeAllDue()).isInstanceOf(ConflictException.class);
		assertThat(tableCounts()).isEqualTo(before);

		// compter ne modifie rien : le dry-run reste possible pendant une synchro
		assertThat(retentionService.purge(B, true, adminId).dryRun()).isTrue();

		// un run planté (RUNNING depuis plus de 30 minutes) ne bloque pas la purge
		jdbc.sql("update sync_run set started_at = :at where status = 'RUNNING'")
			.param("at", OffsetDateTime.parse("2027-08-20T00:00:00Z"))
			.update();
		assertThat(retentionService.purgeAllDue()).extracting(PurgeReport::academicYear).containsExactly(A, B);
	}

	@Test
	void syncIgnoresAYearWhoseStoredPurgeDateIsReached() {
		// purge_on stocké au 1er août alors que le libellé dit 2028-08-20 : la date en base fait foi (aussi)
		jdbc.sql("update academic_year set start_date = '2027-01-01', purge_on = '2027-08-01' where label = :l")
			.param("l", C)
			.update();
		SourceSemester semester = new SourceSemester(800001L, "S1", "Semestre 1", C, LocalDate.of(2027, 9, 1),
				LocalDate.of(2028, 1, 31), "INFO");
		doReturn(List.of(semester)).when(source).currentSemesters();
		Map<String, Long> before = tableCounts();

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.skippedSemesters()).isEqualTo(1);
		verify(source, never()).programme(any());
		Map<String, Long> after = tableCounts();
		after.put("sync_run", before.get("sync_run"));
		assertThat(after).isEqualTo(before);
	}

	@Test
	void sessionOfAPurgedAccountGets401() throws Exception {
		RequestPostProcessor student = as(EvalioPrincipal.of(b.accountId, b.studentIds.get(0), "h", false));
		mockMvc.perform(get("/api/me/features").with(student)).andExpect(status().isOk());

		retentionService.purge(B, false, adminId);

		mockMvc.perform(get("/api/me/features").with(student))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	// --- semis ---------------------------------------------------------------------------------------------------------

	private record Year(UUID yearId, UUID semesterId, List<UUID> ueIds, List<UUID> moduleIds, List<UUID> evalIds,
			List<UUID> studentIds, UUID accountId) {
	}

	private Year seedYear(String label, int startYear) {
		UUID yearId = UUID.randomUUID();
		jdbc.sql("insert into academic_year (id, label, start_date, end_date, purge_on) values (:id, :l, :s, :e, :p)")
			.param("id", yearId)
			.param("l", label)
			.param("s", LocalDate.of(startYear, 9, 1))
			.param("e", LocalDate.of(startYear + 1, 8, 31))
			.param("p", LocalDate.of(startYear + 1, 8, 20))
			.update();
		UUID semesterId = UUID.randomUUID();
		jdbc.sql("""
				insert into semester (id, scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date,
				  dept_acronym) values (:id, :n, :y, 'S1', 'Semestre 1', :s, :e, 'INFO')""")
			.param("id", semesterId)
			.param("n", ids.incrementAndGet())
			.param("y", yearId)
			.param("s", LocalDate.of(startYear, 9, 1))
			.param("e", LocalDate.of(startYear + 1, 1, 31))
			.update();
		List<UUID> ueIds = new ArrayList<>();
		List<UUID> moduleIds = new ArrayList<>();
		List<UUID> evalIds = new ArrayList<>();
		for (int i = 1; i <= 2; i++) {
			UUID ue = UUID.randomUUID();
			jdbc.sql("insert into ue (id, semester_id, scodoc_ue_id, code, title) values (:id, :s, :n, :c, 'UE')")
				.param("id", ue)
				.param("s", semesterId)
				.param("n", ids.incrementAndGet())
				.param("c", "UE" + i)
				.update();
			ueIds.add(ue);
			UUID module = UUID.randomUUID();
			jdbc.sql("""
					insert into module (id, semester_id, scodoc_moduleimpl_id, code, title, kind)
					values (:id, :s, :n, :c, 'Module', 'RESSOURCE')""")
				.param("id", module)
				.param("s", semesterId)
				.param("n", ids.incrementAndGet())
				.param("c", "R" + i)
				.update();
			moduleIds.add(module);
			UUID evaluation = UUID.randomUUID();
			jdbc.sql("""
					insert into evaluation (id, scodoc_evaluation_id, module_id, title, type, scodoc_type, coefficient)
					values (:id, :n, :m, 'DS', 'DS', 0, 1)""")
				.param("id", evaluation)
				.param("n", ids.incrementAndGet())
				.param("m", module)
				.update();
			evalIds.add(evaluation);
		}
		// 3 coefficients et 3 poids : (m1,ue1) (m1,ue2) (m2,ue1) et (e1,ue1) (e1,ue2) (e2,ue1)
		int[][] links = { { 0, 0 }, { 0, 1 }, { 1, 0 } };
		for (int[] link : links) {
			jdbc.sql("insert into module_ue_coefficient (module_id, ue_id, coefficient) values (:m, :u, 1)")
				.param("m", moduleIds.get(link[0]))
				.param("u", ueIds.get(link[1]))
				.update();
			jdbc.sql("insert into evaluation_ue_weight (evaluation_id, ue_id, weight) values (:e, :u, 1)")
				.param("e", evalIds.get(link[0]))
				.param("u", ueIds.get(link[1]))
				.update();
		}
		List<UUID> students = new ArrayList<>();
		for (int i = 1; i <= 2; i++) {
			UUID student = seedStudent(yearId, label + "-" + i);
			students.add(student);
			enroll(student, semesterId);
			for (UUID evaluation : evalIds) {
				grade(student, evaluation);
			}
			average(student, semesterId, "SEMESTER", null);
			average(student, semesterId, "UE", ueIds.get(0));
		}
		String casUid = "etu." + label;
		pii.add(casUid);
		UUID account = account(casUid, "STUDENT", students.get(0), "2027-06-01T08:00:00Z");
		return new Year(yearId, semesterId, ueIds, moduleIds, evalIds, students, account);
	}

	private UUID seedStudent(UUID yearId, String tag) {
		UUID id = UUID.randomUUID();
		String firstName = "Prenom" + tag;
		String lastName = "Nom" + tag;
		String email = "etu." + tag + "@exemple.fr";
		String nip = "NIP" + ids.incrementAndGet();
		pii.addAll(List.of(firstName, lastName, email, nip));
		jdbc.sql("""
				insert into student (id, scodoc_etudid, nip, email, first_name, last_name, academic_year_id,
				  last_synced_at) values (:id, :n, :nip, :email, :first, :last, :y, now())""")
			.param("id", id)
			.param("n", ids.incrementAndGet())
			.param("nip", nip)
			.param("email", email)
			.param("first", firstName)
			.param("last", lastName)
			.param("y", yearId)
			.update();
		return id;
	}

	private void enroll(UUID student, UUID semester) {
		jdbc.sql("insert into enrollment (student_id, semester_id, group_label, state) values (:s, :m, 'G1', 'I')")
			.param("s", student)
			.param("m", semester)
			.update();
	}

	private void grade(UUID student, UUID evaluation) {
		jdbc.sql("""
				insert into grade (student_id, evaluation_id, status, score, max_score, first_seen_at, updated_at)
				values (:s, :e, 'NOTE', 12.5, 20, now(), now())""")
			.param("s", student)
			.param("e", evaluation)
			.update();
	}

	private void average(UUID student, UUID semester, String scope, UUID ueId) {
		jdbc.sql("""
				insert into official_average (student_id, semester_id, scope, ue_id, value)
				values (:s, :m, :scope, :ue, 11.0)""")
			.param("s", student)
			.param("m", semester)
			.param("scope", (ueId == null) ? scope : "UE")
			.param("ue", ueId)
			.update();
	}

	private UUID account(String casUid, String role, UUID studentId, String lastLogin) {
		UUID id = jdbc.sql("""
				insert into app_user (cas_uid, student_id, role, last_login_at) values (:c, :s, :r, :l)
				returning id""")
			.param("c", casUid)
			.param("s", studentId)
			.param("r", role)
			.param("l", OffsetDateTime.parse(lastLogin))
			.query(UUID.class)
			.single();
		pii.add(casUid);
		jdbc.sql("insert into user_settings (user_id) values (:id)").param("id", id).update();
		return id;
	}

	private void insertSyncRun(String startedAt) {
		jdbc.sql("""
				insert into sync_run (trigger, status, started_at, finished_at)
				values ('SCHEDULED', 'SUCCESS', :at, :at)""")
			.param("at", OffsetDateTime.parse(startedAt))
			.update();
	}

	private void insertAudit(String at) {
		jdbc.sql("insert into audit_log (at, action, target) values (:at, 'LINK', 'student:x')")
			.param("at", OffsetDateTime.parse(at))
			.update();
	}

	// --- lecture -------------------------------------------------------------------------------------------------------

	/** Lignes de chaque table purgée. */
	private Map<String, Long> tableCounts() {
		Map<String, Long> counts = new LinkedHashMap<>();
		for (String table : RetentionRepository.PURGED_TABLES) {
			counts.put(table, jdbc.sql("select count(*) from " + table).query(Long.class).single());
		}
		return counts;
	}

	/** Semestres et étudiants encore en base pour les ids semés de cette année. */
	private Map<String, Long> rowsOfYear(Year year) {
		return Map.of(
				"semester", jdbc.sql("select count(*) from semester where id = :id")
					.param("id", year.semesterId)
					.query(Long.class)
					.single(),
				"student", jdbc.sql("select count(*) from student where id in (:ids)")
					.param("ids", year.studentIds)
					.query(Long.class)
					.single());
	}

	/** Plus aucune ligne liée à cette année : table par table, par les ids semés. */
	private void assertNoRowOfYear(Year year) {
		Map<String, String> queries = new LinkedHashMap<>();
		queries.put("academic_year", "select count(*) from academic_year where id = :y");
		queries.put("semester", "select count(*) from semester where academic_year_id = :y");
		queries.put("student", "select count(*) from student where academic_year_id = :y");
		queries.put("ue", "select count(*) from ue where id in (:ues)");
		queries.put("module", "select count(*) from module where id in (:modules)");
		queries.put("evaluation", "select count(*) from evaluation where id in (:evals)");
		queries.put("module_ue_coefficient", "select count(*) from module_ue_coefficient where module_id in (:modules)");
		queries.put("evaluation_ue_weight", "select count(*) from evaluation_ue_weight where evaluation_id in (:evals)");
		queries.put("enrollment", "select count(*) from enrollment where semester_id = :sem or student_id in (:studs)");
		queries.put("grade", "select count(*) from grade where evaluation_id in (:evals) or student_id in (:studs)");
		queries.put("official_average",
				"select count(*) from official_average where semester_id = :sem or student_id in (:studs)");
		queries.put("app_user", "select count(*) from app_user where student_id in (:studs)");
		queries.put("user_settings", "select count(*) from user_settings where user_id = :account");
		queries.forEach((table, sql) -> assertThat(jdbc.sql(sql)
			.param("y", year.yearId)
			.param("sem", year.semesterId)
			.param("ues", year.ueIds)
			.param("modules", year.moduleIds)
			.param("evals", year.evalIds)
			.param("studs", year.studentIds)
			.param("account", year.accountId)
			.query(Long.class)
			.single()).as(table).isZero());
	}

	private List<String> casUids() {
		return jdbc.sql("select cas_uid from app_user").query(String.class).list();
	}

	/** Compteurs attendus, dans l'ordre de {@link RetentionRepository#COUNTER_KEYS}. */
	private static Map<String, Long> expected(long... values) {
		Map<String, Long> expected = new LinkedHashMap<>();
		for (int i = 0; i < values.length; i++) {
			expected.put(RetentionRepository.COUNTER_KEYS.get(i), values[i]);
		}
		return expected;
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
