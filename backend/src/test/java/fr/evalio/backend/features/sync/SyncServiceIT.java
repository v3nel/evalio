package fr.evalio.backend.features.sync;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.scodoc.ScoDocPermissionException;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceGrade;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Synchronisation de bout en bout sur PostgreSQL (Testcontainers), avec la source mock (2 semestres, 3 étudiants,
 * 43 notes, 54 moyennes) espionnée pour simuler des changements et des pannes.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SyncServiceIT {

	private static final long S1 = 900001L;
	private static final long S2 = 900002L;
	private static final long CAMILLE = 990001L;
	private static final long LUCAS = 990002L;
	private static final int MOCK_GRADES = 43;
	private static final int MOCK_AVERAGES = 54;

	/**
	 * Horloge qui avance normalement mais part du 1er décembre 2026 : les données mock (année 2026-2027, purgée le
	 * 20 août 2027) restent synchronisables quelle que soit la date d'exécution des tests.
	 */
	@TestConfiguration(proxyBeanMethods = false)
	static class FixedYearClock {

		@Bean
		@Primary
		Clock testClock() {
			Instant anchor = Instant.parse("2026-12-01T09:00:00Z");
			return Clock.offset(Clock.system(TimeConfig.PARIS_ZONE), Duration.between(Instant.now(), anchor));
		}

	}

	@Autowired
	private SyncService syncService;

	@MockitoSpyBean
	private GradesSource source;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Clock clock;

	@Autowired
	private MeterRegistry meterRegistry;

	@BeforeEach
	void cleanDatabase() {
		jdbc.update("delete from academic_year");
		jdbc.update("delete from sync_run");
	}

	@Test
	void firstRunInsertsGrades() {
		SyncReport report = syncService.run(SyncTrigger.MANUAL, "dev");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(report.semesters()).isEqualTo(2);
		assertThat(report.students()).isEqualTo(3);
		assertThat(report.bulletins()).isEqualTo(5);
		assertThat(report.unpublishedBulletins()).isEqualTo(1);
		assertThat(report.gradesUpserted()).isEqualTo(MOCK_GRADES);
		assertThat(report.errors()).isZero();
		assertThat(count("grade")).isEqualTo(MOCK_GRADES);
		assertThat(count("official_average")).isEqualTo(MOCK_AVERAGES);
		assertThat(count("student")).isEqualTo(3);
		assertThat(count("enrollment")).isEqualTo(5);
		assertThat(count("evaluation")).isEqualTo(17);
		assertThat(jdbc.queryForObject("select purge_on from academic_year where label = '2026-2027'", LocalDate.class))
			.isEqualTo(LocalDate.of(2027, 8, 20));
		// ABJ, DISP et ATT n'ont jamais de valeur
		assertThat(jdbc.queryForObject("select count(*) from grade where status in ('ABJ', 'DISP', 'ATT')",
				Integer.class))
			.isEqualTo(jdbc.queryForObject("select count(*) from grade where score is null and status <> 'ABS'",
					Integer.class));

		Map<String, Object> run = jdbc.queryForMap("select * from sync_run where id = ?", report.runId());
		assertThat(run).containsEntry("status", "SUCCESS")
			.containsEntry("trigger", "MANUAL")
			.containsEntry("triggered_by", "dev")
			.containsEntry("students", 3)
			.containsEntry("grades_upserted", MOCK_GRADES)
			.containsEntry("errors", 0);
		assertThat(run.get("finished_at")).isNotNull();
		assertThat(run.get("error_summary")).isNull();
	}

	@Test
	void secondRunChangesNothing() {
		syncService.run(SyncTrigger.SCHEDULED, "system");
		List<Map<String, Object>> gradesBefore = gradeRows();
		List<Map<String, Object>> averagesBefore = averageRows();
		List<Map<String, Object>> catalogBefore = catalogRows();

		SyncReport second = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(second.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(second.gradesUpserted()).isZero();
		assertThat(second.gradesDeleted()).isZero();
		assertThat(gradeRows()).isEqualTo(gradesBefore);
		assertThat(averageRows()).isEqualTo(averagesBefore);
		assertThat(catalogRows()).isEqualTo(catalogBefore);
		assertThat(jdbc.queryForObject("select grades_upserted from sync_run where id = ?", Integer.class,
				second.runId()))
			.isZero();
	}

	@Test
	void changedGradeUpdatesOnlyThatRow() {
		syncService.run(SyncTrigger.SCHEDULED, "system");
		List<Map<String, Object>> before = gradeRows();
		SourceBulletin original = bulletinOf(S1, CAMILLE);
		SourceGrade changed = original.grades().stream()
			.filter(grade -> grade.status() == GradeStatus.NOTE)
			.findFirst()
			.orElseThrow();
		List<SourceGrade> grades = new ArrayList<>(original.grades());
		grades.set(grades.indexOf(changed), new SourceGrade(changed.evaluationExternalId(), GradeStatus.NOTE,
				changed.score().compareTo(new BigDecimal("19")) == 0 ? new BigDecimal("18") : new BigDecimal("19"),
				changed.maxScore()));
		stubBulletin(S1, CAMILLE, new SourceBulletin(true, grades, original.averages()));

		SyncReport second = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(second.gradesUpserted()).isEqualTo(1);
		List<Map<String, Object>> after = gradeRows();
		List<Map<String, Object>> differences = new ArrayList<>();
		for (int i = 0; i < after.size(); i++) {
			if (!after.get(i).equals(before.get(i))) {
				differences.add(after.get(i));
				assertThat(after.get(i).get("first_seen_at")).isEqualTo(before.get(i).get("first_seen_at"));
				assertThat((Timestamp) after.get(i).get("updated_at"))
					.isAfter((Timestamp) before.get(i).get("updated_at"));
			}
		}
		assertThat(differences).hasSize(1);
		assertThat(differences.getFirst().get("scodoc_evaluation_id")).isEqualTo(changed.evaluationExternalId());
	}

	@Test
	void gradeMissingFromPublishedBulletinIsDeleted() {
		syncService.run(SyncTrigger.SCHEDULED, "system");
		SourceBulletin original = bulletinOf(S1, CAMILLE);
		stubBulletin(S1, CAMILLE,
				new SourceBulletin(true, original.grades().subList(1, original.grades().size()),
						original.averages().subList(1, original.averages().size())));

		SyncReport second = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(second.gradesDeleted()).isEqualTo(1);
		assertThat(count("grade")).isEqualTo(MOCK_GRADES - 1);
		assertThat(count("official_average")).isEqualTo(MOCK_AVERAGES - 1);
	}

	@Test
	void unpublishedBulletinKeepsExistingGrades() {
		syncService.run(SyncTrigger.SCHEDULED, "system");
		List<Map<String, Object>> before = gradeRows();
		stubBulletin(S1, CAMILLE, new SourceBulletin(false, List.of(), List.of()));

		SyncReport second = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(second.status()).isEqualTo(SyncStatus.SUCCESS);
		// celui de Camille en S1, plus celui de Lucas en S2 (non publié dans le mock)
		assertThat(second.unpublishedBulletins()).isEqualTo(2);
		assertThat(second.gradesDeleted()).isZero();
		assertThat(gradeRows()).isEqualTo(before);
		assertThat(count("official_average")).isEqualTo(MOCK_AVERAGES);
	}

	@Test
	void gradeOfUnknownEvaluationIsSkipped() {
		SourceBulletin original = bulletinOf(S1, CAMILLE);
		List<SourceGrade> grades = new ArrayList<>(original.grades());
		grades.add(new SourceGrade(123456789L, GradeStatus.NOTE, new BigDecimal("12"), new BigDecimal("20")));
		stubBulletin(S1, CAMILLE, new SourceBulletin(true, grades, original.averages()));

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(report.gradesSkipped()).isEqualTo(1);
		assertThat(count("grade")).isEqualTo(MOCK_GRADES);
	}

	@Test
	void failingBulletinGivesPartial() {
		doThrow(new IllegalStateException("Panne sur Lucas Exemple lucas.exemple@etu.umontpellier.fr"))
			.when(source).bulletin(semester(S1), student(LUCAS));

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.PARTIAL);
		assertThat(report.errors()).isEqualTo(1);
		assertThat(report.bulletins()).isEqualTo(4);
		// les autres étudiants sont à jour : 13 + 4 (Camille) + 13 (Sacha), Lucas n'a pas de note en S2
		assertThat(count("grade")).isEqualTo(MOCK_GRADES - 13);
		Map<String, Object> run = jdbc.queryForMap("select * from sync_run where id = ?", report.runId());
		assertThat(run).containsEntry("status", "PARTIAL").containsEntry("errors", 1);
		assertThat((String) run.get("error_summary"))
			.isEqualTo("etudid " + LUCAS + " (formsemestre " + S1 + ") : IllegalStateException")
			.doesNotContain("Lucas", "Exemple", "@");
	}

	@Test
	void concurrentRunIsRefused() {
		jdbc.update("insert into sync_run (trigger, status, started_at) values ('SCHEDULED', 'RUNNING', ?)",
				Timestamp.from(clock.instant().minus(Duration.ofMinutes(5))));

		assertThatThrownBy(() -> syncService.run(SyncTrigger.MANUAL, "admin"))
			.isInstanceOfSatisfying(ConflictException.class,
					ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.SYNC_RUNNING));
		assertThat(count("sync_run")).isEqualTo(1);
		verify(source, never()).currentSemesters();
	}

	@Test
	void staleRunningRunIsMarkedFailed() {
		jdbc.update("insert into sync_run (trigger, status, started_at) values ('SCHEDULED', 'RUNNING', ?)",
				Timestamp.from(clock.instant().minus(Duration.ofHours(2))));

		SyncReport report = syncService.run(SyncTrigger.MANUAL, "admin");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(jdbc.queryForList("select status from sync_run where id <> ?", String.class, report.runId()))
			.containsExactly("FAILED");
		assertThat(jdbc.queryForObject("select count(*) from sync_run where finished_at is null", Integer.class))
			.isZero();
	}

	@Test
	void syncRunIsRecordedEvenOnCrash() {
		doThrow(new ScoDocPermissionException("ScoDoc a répondu 403")).when(source)
			.bulletin(semester(S1), student(LUCAS));

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.FAILED);
		Map<String, Object> run = jdbc.queryForMap("select * from sync_run where id = ?", report.runId());
		assertThat(run).containsEntry("status", "FAILED");
		assertThat(run.get("finished_at")).isNotNull();
		assertThat((String) run.get("error_summary")).contains("ScoDocPermissionException");
		// droits ScoDoc refusés : arrêt, le semestre suivant n'est pas tenté
		verify(source, never()).programme(semester(S2));
		assertThat(jdbc.queryForObject("select count(*) from sync_run where status = 'RUNNING'", Integer.class))
			.isZero();
	}

	@Test
	void unexpectedCrashOfTheSourceIsRecordedAsFailed() {
		doThrow(new IllegalStateException("boom")).when(source).currentSemesters();

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.FAILED);
		assertThat(jdbc.queryForObject("select error_summary from sync_run where id = ?", String.class,
				report.runId()))
			.isEqualTo("arrêt : IllegalStateException");
		// un run peut être relancé tout de suite après
		assertThat(syncService.run(SyncTrigger.SCHEDULED, "system").status()).isEqualTo(SyncStatus.FAILED);
	}

	@Test
	void noCurrentSemesterGivesQuickEmptySuccess() {
		doReturn(List.of()).when(source).currentSemesters();

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(report.semesters()).isZero();
		assertThat(count("academic_year")).isZero();
	}

	@Test
	void purgedAcademicYearIsNeverReimported() {
		SourceSemester old = new SourceSemester(800001L, "S1", "Semestre 1", "2025-2026", LocalDate.of(2025, 9, 1),
				LocalDate.of(2026, 1, 31), "INFO");
		doReturn(List.of(old)).when(source).currentSemesters();

		SyncReport report = syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		assertThat(report.skippedSemesters()).isEqualTo(1);
		assertThat(count("academic_year")).isZero();
		verify(source, never()).programme(any());
	}

	@Test
	void studentReadsWorkDuringSync() {
		// pendant la sync du S2, Camille lit ses notes du S1 (écrites et validées, une transaction par étudiant)
		CompletableFuture<Integer> camilleGrades = new CompletableFuture<>();
		doAnswer(invocation -> {
			camilleGrades.complete(CompletableFuture
				.supplyAsync(() -> jdbc.queryForObject("""
						select count(*) from grade g
						join student st on st.id = g.student_id
						join evaluation e on e.id = g.evaluation_id
						join module m on m.id = e.module_id
						join semester se on se.id = m.semester_id
						where st.scodoc_etudid = ? and se.scodoc_formsemestre_id = ?""", Integer.class, CAMILLE, S1))
				.get(5, TimeUnit.SECONDS));
			return invocation.callRealMethod();
		}).when(source).bulletin(semester(S2), student(LUCAS));

		syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(camilleGrades).isCompletedWithValue(13);
	}

	@Test
	void metricsAreRecorded() {
		double before = meterRegistry.counter(SyncService.METRIC_GRADES_UPSERTED).count();

		syncService.run(SyncTrigger.SCHEDULED, "system");

		assertThat(meterRegistry.counter(SyncService.METRIC_GRADES_UPSERTED).count() - before)
			.isEqualTo(MOCK_GRADES);
		assertThat(meterRegistry.find(SyncService.METRIC_DURATION).tag("status", "SUCCESS").timer())
			.isNotNull()
			.satisfies(timer -> assertThat(timer.count()).isPositive());
	}

	@Test
	void startThenExecuteGivesTheRunIdBeforeTheWork() {
		UUID runId = syncService.start(SyncTrigger.MANUAL, "admin-id");
		assertThat(jdbc.queryForObject("select status from sync_run where id = ?", String.class, runId))
			.isEqualTo("RUNNING");
		assertThatThrownBy(() -> syncService.start(SyncTrigger.MANUAL, "admin-id"))
			.isInstanceOf(ConflictException.class);

		SyncReport report = syncService.execute(runId);

		assertThat(report.runId()).isEqualTo(runId);
		assertThat(jdbc.queryForObject("select status from sync_run where id = ?", String.class, runId))
			.isEqualTo("SUCCESS");
	}

	@Test
	void abandonedRunIsFailedAndReleasesTheLock() {
		UUID runId = syncService.start(SyncTrigger.MANUAL, "admin-id");

		syncService.abandon(runId, new IllegalStateException("message jamais enregistré : jean.dupont@univ.fr"));

		Map<String, Object> run = jdbc.queryForMap("select * from sync_run where id = ?", runId);
		assertThat(run).containsEntry("status", "FAILED").containsEntry("errors", 1);
		assertThat((String) run.get("error_summary")).isEqualTo("Run non lancé : IllegalStateException");
		assertThat(syncService.start(SyncTrigger.MANUAL, "admin-id")).isNotEqualTo(runId);
	}

	// ----------------------------------------------------------------------------------------------------------

	private int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	private List<Map<String, Object>> gradeRows() {
		return jdbc.queryForList("""
				select s.scodoc_etudid, e.scodoc_evaluation_id, g.status, g.score, g.max_score, g.first_seen_at,
				       g.updated_at
				from grade g join student s on s.id = g.student_id join evaluation e on e.id = g.evaluation_id
				order by 1, 2""");
	}

	private List<Map<String, Object>> averageRows() {
		return jdbc.queryForList("""
				select id, student_id, semester_id, scope, ue_id, module_id, value, promo_avg, promo_count, rank
				from official_average order by id""");
	}

	private List<Map<String, Object>> catalogRows() {
		List<Map<String, Object>> rows = new ArrayList<>();
		rows.addAll(jdbc.queryForList("select * from semester order by id"));
		rows.addAll(jdbc.queryForList("select * from ue order by id"));
		rows.addAll(jdbc.queryForList("select * from module order by id"));
		rows.addAll(jdbc.queryForList("select * from evaluation order by id"));
		rows.addAll(jdbc.queryForList("select * from module_ue_coefficient order by module_id, ue_id"));
		rows.addAll(jdbc.queryForList("select * from evaluation_ue_weight order by evaluation_id, ue_id"));
		rows.addAll(jdbc.queryForList("select * from enrollment order by student_id, semester_id"));
		return rows;
	}

	private SourceBulletin bulletinOf(long semesterId, long etudid) {
		SourceSemester semester = source.currentSemesters()
			.stream()
			.filter(s -> s.externalId() == semesterId)
			.findFirst()
			.orElseThrow();
		SourceStudent student = source.students(semester)
			.stream()
			.filter(s -> s.externalId() == etudid)
			.findFirst()
			.orElseThrow();
		return source.bulletin(semester, student);
	}

	private void stubBulletin(long semesterId, long etudid, SourceBulletin bulletin) {
		doReturn(bulletin).when(source).bulletin(semester(semesterId), student(etudid));
	}

	private static SourceSemester semester(long externalId) {
		return argThat(semester -> semester != null && semester.externalId() == externalId);
	}

	private static SourceStudent student(long externalId) {
		return argThat(student -> student != null && student.externalId() == externalId);
	}

}
