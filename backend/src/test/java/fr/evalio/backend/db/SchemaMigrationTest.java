package fr.evalio.backend.db;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import fr.evalio.backend.TestcontainersConfiguration;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Vérifie les migrations Flyway V1 à V4 sur un vrai PostgreSQL 17 (Testcontainers) :
 * application, structure, contraintes métier et cascade de purge RGPD depuis academic_year.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("test")
class SchemaMigrationTest {

	private static final String FOREIGN_KEY_VIOLATION = "23503";

	private static final String UNIQUE_VIOLATION = "23505";

	private static final String CHECK_VIOLATION = "23514";

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Flyway flyway;

	@BeforeEach
	void cleanDatabase() {
		jdbc.execute("""
				TRUNCATE TABLE
					audit_log, sync_run, user_settings, app_user,
					official_average, grade, enrollment, student,
					evaluation_ue_weight, evaluation, module_ue_coefficient, module, ue, semester, academic_year
				CASCADE
				""");
	}

	@Test
	void appliesAllMigrationsInOrderAndValidates() {
		assertThatCode(() -> flyway.validate()).doesNotThrowAnyException();

		MigrationInfo[] applied = flyway.info().applied();
		assertThat(Arrays.stream(applied).map(m -> m.getVersion().getVersion()))
			.containsExactly("1", "2", "3", "4", "5", "6");
		assertThat(Arrays.stream(applied).map(MigrationInfo::getDescription))
			.containsExactly("referentiel", "etudiants notes", "comptes", "exploitation",
					"moyennes promo facultatives", "unaccent");
		assertThat(applied).allMatch(m -> m.getState() == MigrationState.SUCCESS);
		assertThat(flyway.info().pending()).isEmpty();
	}

	@Test
	void unaccentExtensionIsInstalled() {
		// V6 : sans elle, GET /api/me/search échoue (la requête appelle unaccent()).
		assertThat(jdbc.queryForObject("SELECT unaccent('Systèmes SAÉ')", String.class)).isEqualTo("Systemes SAE");
	}

	@Test
	void createsExpectedTables() {
		List<String> tables = jdbc.queryForList("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
				  AND table_name <> 'flyway_schema_history'
				""", String.class);

		assertThat(tables).containsExactlyInAnyOrder("academic_year", "semester", "ue", "module",
				"module_ue_coefficient", "evaluation", "evaluation_ue_weight", "student", "enrollment", "grade",
				"official_average", "app_user", "user_settings", "sync_run", "audit_log");
	}

	@Test
	void everyForeignKeyIsIndexed() {
		// une FK sans index rend la cascade de purge et les jointures lentes
		List<String> unindexed = jdbc.queryForList("""
				SELECT c.conrelid::regclass || '.' || a.attname
				FROM pg_constraint c
				JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
				WHERE c.contype = 'f' AND c.connamespace = 'public'::regnamespace
				  AND NOT EXISTS (
				      SELECT 1 FROM pg_index i
				      WHERE i.indrelid = c.conrelid AND i.indkey[0] = c.conkey[1])
				""", String.class);

		assertThat(unindexed).isEmpty();
	}

	@Test
	void primaryKeysAreGeneratedUuids() {
		UUID id = jdbc.queryForObject("""
				INSERT INTO academic_year (label, start_date, end_date, purge_on)
				VALUES ('2030-2031', '2030-09-01', '2031-08-31', '2031-09-20') RETURNING id
				""", UUID.class);

		assertThat(id).isNotNull();
	}

	@Nested
	class Referentiel {

		@Test
		void rejectsIncoherentAcademicYearDates() {
			assertSqlState(() -> jdbc.update("""
					INSERT INTO academic_year (label, start_date, end_date, purge_on)
					VALUES ('x', '2026-09-01', '2026-01-01', '2027-09-01')
					"""), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("""
					INSERT INTO academic_year (label, start_date, end_date, purge_on)
					VALUES ('x', '2026-09-01', '2027-08-31', '2026-08-01')
					"""), CHECK_VIOLATION);
		}

		@Test
		void scodocIdentifiersAreUnique() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					INSERT INTO semester (scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date, dept_acronym)
					VALUES (1001, ?, 'S2', 'Semestre 2', '2027-01-15', '2027-06-30', 'INFO')
					""", f.academicYearId), UNIQUE_VIOLATION);
			assertSqlState(() -> jdbc.update("""
					INSERT INTO ue (semester_id, scodoc_ue_id, code, title) VALUES (?, 2001, 'UE1.1', 'Doublon')
					""", f.semesterId), UNIQUE_VIOLATION);
		}

		@Test
		void rejectsUnknownModuleKindAndEvaluationType() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					INSERT INTO module (semester_id, scodoc_moduleimpl_id, code, title, kind)
					VALUES (?, 9999, 'R9', 'X', 'STAGE')
					""", f.semesterId), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("""
					INSERT INTO evaluation (scodoc_evaluation_id, module_id, title, type, scodoc_type, coefficient)
					VALUES (9999, ?, 'X', 'QCM', 0, 1)
					""", f.moduleId), CHECK_VIOLATION);
		}

		@Test
		void rejectsNegativeCoefficients() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					UPDATE module_ue_coefficient SET coefficient = -1 WHERE module_id = ?
					""", f.moduleId), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("UPDATE evaluation SET coefficient = -1 WHERE id = ?", f.evaluationId),
					CHECK_VIOLATION);
		}

	}

	@Nested
	class Notes {

		@Test
		void gradeStatusCheckIsEnforced() {
			Fixture f = Fixture.create(jdbc);

			assertThatThrownBy(() -> jdbc.update("UPDATE grade SET status = 'FOO' WHERE student_id = ?", f.studentId))
				.isInstanceOf(DataIntegrityViolationException.class);
		}

		@Test
		void scoreMustBeNullForAbj() {
			Fixture f = Fixture.create(jdbc);

			assertThatThrownBy(() -> jdbc.update("UPDATE grade SET status = 'ABJ', score = 12 WHERE student_id = ?",
					f.studentId))
				.isInstanceOf(DataIntegrityViolationException.class);
		}

		@Test
		void acceptsValidGradeStatuses() {
			Fixture f = Fixture.create(jdbc);

			assertThatCode(() -> jdbc.update("UPDATE grade SET status = 'ABJ', score = NULL WHERE student_id = ?",
					f.studentId))
				.doesNotThrowAnyException();
			assertThatCode(() -> jdbc.update("UPDATE grade SET status = 'ABS', score = 0 WHERE student_id = ?",
					f.studentId))
				.doesNotThrowAnyException();
		}

		@Test
		void rejectsScoreOutOfRangeOrInconsistentWithStatus() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("UPDATE grade SET score = 21 WHERE student_id = ?", f.studentId),
					CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("UPDATE grade SET score = -1 WHERE student_id = ?", f.studentId),
					CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("UPDATE grade SET status = 'NOTE', score = NULL WHERE student_id = ?",
					f.studentId), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("UPDATE grade SET status = 'DISP', score = 12 WHERE student_id = ?",
					f.studentId), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("UPDATE grade SET status = 'PENDING' WHERE student_id = ?", f.studentId),
					CHECK_VIOLATION);
		}

		@Test
		void rejectsGradeForUnknownEvaluation() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					INSERT INTO grade (student_id, evaluation_id, status, score, first_seen_at, updated_at)
					VALUES (?, gen_random_uuid(), 'NOTE', 10, now(), now())
					""", f.studentId), FOREIGN_KEY_VIOLATION);
		}

		@Test
		void officialAverageScopeMustMatchReferences() {
			Fixture f = Fixture.create(jdbc);

			// UE sans ue_id
			assertSqlState(() -> insertAverage(f, "UE", null, null), CHECK_VIOLATION);
			// SEMESTER avec un module_id
			assertSqlState(() -> insertAverage(f, "SEMESTER", null, f.moduleId), CHECK_VIOLATION);
			// MODULE_IN_UE sans module_id
			assertSqlState(() -> insertAverage(f, "MODULE_IN_UE", f.ueId, null), CHECK_VIOLATION);

			assertThatCode(() -> insertAverage(f, "MODULE_IN_UE", f.ueId, f.moduleId)).doesNotThrowAnyException();
		}

		@Test
		void officialAverageIsUniquePerScopeEvenWithNulls() {
			Fixture f = Fixture.create(jdbc);
			insertAverage(f, "SEMESTER", null, null);

			assertSqlState(() -> insertAverage(f, "SEMESTER", null, null), UNIQUE_VIOLATION);
		}

		@Test
		void promoStatisticsAreOptional() {
			// V5 : sans l'option ScoDoc show_moypromo, ni moyenne ni effectif de promo
			Fixture f = Fixture.create(jdbc);

			assertThatCode(() -> jdbc.update("""
					INSERT INTO official_average (student_id, semester_id, scope, value, promo_avg, promo_count, rank)
					VALUES (?, ?, 'SEMESTER', 12.5, NULL, NULL, NULL)
					""", f.studentId, f.semesterId)).doesNotThrowAnyException();
			assertSqlState(() -> jdbc.update("""
					INSERT INTO official_average (student_id, semester_id, scope, ue_id, value, promo_count)
					VALUES (?, ?, 'UE', ?, 12.5, -1)
					""", f.studentId, f.semesterId, f.ueId), CHECK_VIOLATION);
		}

		private void insertAverage(Fixture f, String scope, UUID ueId, UUID moduleId) {
			jdbc.update("""
					INSERT INTO official_average (student_id, semester_id, scope, ue_id, module_id, value, promo_avg, promo_count)
					VALUES (?, ?, ?, ?, ?, 12.5, 11, 80)
					""", f.studentId, f.semesterId, scope, ueId, moduleId);
		}

	}

	@Nested
	class Comptes {

		@Test
		void userSettingsHaveSafeDefaults() {
			Fixture f = Fixture.create(jdbc);
			jdbc.update("INSERT INTO user_settings (user_id) VALUES (?)", f.studentUserId);

			assertThat(jdbc.queryForObject("SELECT theme FROM user_settings WHERE user_id = ?", String.class,
					f.studentUserId))
				.isEqualTo("system");
			assertThat(jdbc.queryForObject("SELECT notify_on_new_grade FROM user_settings WHERE user_id = ?",
					Boolean.class, f.studentUserId))
				.isFalse();
		}

		@Test
		void rejectsUnknownRoleAndTheme() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					INSERT INTO app_user (cas_uid, role, last_login_at) VALUES ('prof', 'TEACHER', now())
					"""), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("INSERT INTO user_settings (user_id, theme) VALUES (?, 'blue')",
					f.studentUserId), CHECK_VIOLATION);
		}

		@Test
		void casUidAndStudentLinkAreUnique() {
			Fixture f = Fixture.create(jdbc);

			assertSqlState(() -> jdbc.update("""
					INSERT INTO app_user (cas_uid, role, last_login_at) VALUES ('e1234567', 'ADMIN', now())
					"""), UNIQUE_VIOLATION);
			assertSqlState(() -> jdbc.update("""
					INSERT INTO app_user (cas_uid, student_id, role, last_login_at) VALUES ('autre', ?, 'STUDENT', now())
					""", f.studentId), UNIQUE_VIOLATION);
		}

		@Test
		void firstLoginHasNoPreviousLogin() {
			Fixture f = Fixture.create(jdbc);

			assertThat(jdbc.queryForObject("SELECT previous_login_at FROM app_user WHERE id = ?", Object.class,
					f.studentUserId))
				.isNull();
			assertSqlState(() -> jdbc.update("""
					UPDATE app_user SET previous_login_at = last_login_at + interval '1 day' WHERE id = ?
					""", f.studentUserId), CHECK_VIOLATION);
		}

	}

	@Nested
	class Exploitation {

		@Test
		void onlyOneSyncRunCanBeRunning() {
			jdbc.update("INSERT INTO sync_run (trigger, status) VALUES ('SCHEDULED', 'RUNNING')");

			assertSqlState(() -> jdbc.update("INSERT INTO sync_run (trigger, status) VALUES ('SCHEDULED', 'RUNNING')"),
					UNIQUE_VIOLATION);
			assertThatCode(() -> jdbc.update("""
					INSERT INTO sync_run (trigger, status, finished_at) VALUES ('SCHEDULED', 'SUCCESS', now())
					""")).doesNotThrowAnyException();
		}

		@Test
		void syncRunStatusAndFinishedAtMustAgree() {
			assertSqlState(() -> jdbc.update("""
					INSERT INTO sync_run (trigger, status, finished_at) VALUES ('SCHEDULED', 'RUNNING', now())
					"""), CHECK_VIOLATION);
			assertSqlState(() -> jdbc.update("INSERT INTO sync_run (trigger, status) VALUES ('SCHEDULED', 'FAILED')"),
					CHECK_VIOLATION);
		}

		@Test
		void auditLogStoresJsonDetails() {
			jdbc.update("""
					INSERT INTO audit_log (action, target, details)
					VALUES ('PURGE', 'academic_year:2026-2027', '{"grade": 1200}'::jsonb)
					""");

			assertThat(jdbc.queryForObject("SELECT (details ->> 'grade')::int FROM audit_log", Integer.class))
				.isEqualTo(1200);
			assertThat(jdbc.queryForObject("SELECT at IS NOT NULL FROM audit_log", Boolean.class)).isTrue();
		}

	}

	@Nested
	class PurgeAnnuelle {

		@Test
		void deletingAcademicYearCascadesToEverything() {
			Fixture f = Fixture.create(jdbc);
			jdbc.update("INSERT INTO user_settings (user_id) VALUES (?)", f.studentUserId);
			jdbc.update("""
					INSERT INTO official_average (student_id, semester_id, scope, value, promo_avg, promo_count)
					VALUES (?, ?, 'SEMESTER', 12, 11, 80)
					""", f.studentId, f.semesterId);

			jdbc.update("DELETE FROM academic_year WHERE id = ?", f.academicYearId);

			for (String table : List.of("semester", "ue", "module", "module_ue_coefficient", "evaluation",
					"evaluation_ue_weight", "student", "enrollment", "grade", "official_average", "user_settings")) {
				assertThat(count(table)).as(table).isZero();
			}
			// le compte étudiant disparaît avec sa fiche, le compte admin (sans fiche) survit
			assertThat(jdbc.queryForList("SELECT role FROM app_user", String.class)).containsExactly("ADMIN");
		}

		@Test
		void purgingStudentAccountsDoesNotBlockOnAuditLog() {
			Fixture f = Fixture.create(jdbc);
			jdbc.update("INSERT INTO audit_log (actor_user_id, action, target) VALUES (?, 'VIEW_GRADES', 'module')",
					f.studentUserId);

			jdbc.update("DELETE FROM academic_year WHERE id = ?", f.academicYearId);

			// la ligne reste (purgée par date dans l'issue 27) mais n'est plus rattachée au compte supprimé
			assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE actor_user_id IS NULL", Integer.class))
				.isEqualTo(1);
		}

		private int count(String table) {
			return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
		}

	}

	private static void assertSqlState(ThrowingCallable call, String expectedSqlState) {
		assertThatThrownBy(call).isInstanceOf(DataAccessException.class)
			.satisfies(e -> assertThat(sqlState(e)).isEqualTo(expectedSqlState));
	}

	private static String sqlState(Throwable e) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t instanceof SQLException sql && sql.getSQLState() != null) {
				return sql.getSQLState();
			}
		}
		return null;
	}

	/** Jeu de données minimal : une année, un semestre, une UE, une ressource, une évaluation notée. */
	private record Fixture(UUID academicYearId, UUID semesterId, UUID ueId, UUID moduleId, UUID evaluationId,
			UUID studentId, UUID studentUserId, UUID adminUserId) {

		static Fixture create(JdbcTemplate jdbc) {
			UUID year = jdbc.queryForObject("""
					INSERT INTO academic_year (label, start_date, end_date, purge_on)
					VALUES ('2026-2027', '2026-09-01', '2027-08-31', '2027-08-20')
					RETURNING id
					""", UUID.class);
			UUID semester = jdbc.queryForObject("""
					INSERT INTO semester (scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date, dept_acronym)
					VALUES (1001, ?, 'S1', 'Semestre 1', '2026-09-01', '2027-01-15', 'INFO') RETURNING id
					""", UUID.class, year);
			UUID ue = jdbc.queryForObject("""
					INSERT INTO ue (semester_id, scodoc_ue_id, code, title, ects, position)
					VALUES (?, 2001, 'UE1.1', 'Réaliser un développement d''application', 5, 1) RETURNING id
					""", UUID.class, semester);
			UUID module = jdbc.queryForObject("""
					INSERT INTO module (semester_id, scodoc_moduleimpl_id, code, title, kind, position)
					VALUES (?, 3001, 'R1.01', 'Initiation au développement', 'RESSOURCE', 1) RETURNING id
					""", UUID.class, semester);
			jdbc.update("INSERT INTO module_ue_coefficient (module_id, ue_id, coefficient) VALUES (?, ?, 12)", module, ue);
			UUID evaluation = jdbc.queryForObject("""
					INSERT INTO evaluation (scodoc_evaluation_id, module_id, title, type, scodoc_type, eval_date, coefficient)
					VALUES (4001, ?, 'DS1', 'DS', 0, '2026-10-10', 2) RETURNING id
					""", UUID.class, module);
			jdbc.update("INSERT INTO evaluation_ue_weight (evaluation_id, ue_id, weight) VALUES (?, ?, 1)", evaluation, ue);
			UUID student = jdbc.queryForObject("""
					INSERT INTO student (scodoc_etudid, nip, email, first_name, last_name, academic_year_id, last_synced_at)
					VALUES (5001, '22100001', 'etudiant@etu.umontpellier.fr', 'Prénom', 'Nom', ?, now()) RETURNING id
					""", UUID.class, year);
			jdbc.update("""
					INSERT INTO enrollment (student_id, semester_id, group_label, state) VALUES (?, ?, 'G1', 'I')
					""", student, semester);
			jdbc.update("""
					INSERT INTO grade (student_id, evaluation_id, status, score, first_seen_at, updated_at)
					VALUES (?, ?, 'NOTE', 14.5, now(), now())
					""", student, evaluation);
			UUID studentUser = jdbc.queryForObject("""
					INSERT INTO app_user (cas_uid, student_id, role, last_login_at) VALUES ('e1234567', ?, 'STUDENT', now())
					RETURNING id
					""", UUID.class, student);
			UUID adminUser = jdbc.queryForObject("""
					INSERT INTO app_user (cas_uid, role, last_login_at) VALUES ('admin01', 'ADMIN', now()) RETURNING id
					""", UUID.class);
			return new Fixture(year, semester, ue, module, evaluation, student, studentUser, adminUser);
		}

	}

}
