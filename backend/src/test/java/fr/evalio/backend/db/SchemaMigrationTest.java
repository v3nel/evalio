package fr.evalio.backend.db;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import fr.evalio.backend.TestcontainersConfiguration;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("test")
class SchemaMigrationTest {

	private static final String FOREIGN_KEY_VIOLATION = "23503";

	private static final String UNIQUE_VIOLATION = "23505";

	private static final String CHECK_VIOLATION = "23514";

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Flyway flyway;

	@BeforeEach
	void cleanDatabase() {
		jdbcTemplate.execute("""
				TRUNCATE TABLE
					journal_acces,
					consentement,
					note_historique,
					note,
					evaluation,
					enseignement,
					coefficient_ue,
					ressource,
					ue,
					inscription,
					groupe,
					semestre,
					annee_universitaire,
					enseignant,
					etudiant,
					departement,
					utilisateur
				RESTART IDENTITY CASCADE
				""");
	}

	@Test
	void flywayAppliesInitialMigrationAndValidatesCleanly() {
		assertThatCode(() -> flyway.validate()).doesNotThrowAnyException();

		MigrationInfo[] applied = flyway.info().applied();
		assertThat(applied).isNotEmpty();
		assertThat(applied[0].getVersion().getVersion()).isEqualTo("1");
		assertThat(applied[0].getDescription()).isEqualTo("init");
		assertThat(applied[0].getState()).isEqualTo(MigrationState.SUCCESS);
		assertThat(flyway.info().pending()).isEmpty();
	}

	@Test
	void createsAllExpectedTablesIndexesAndTriggers() {
		List<String> tables = jdbcTemplate.queryForList("""
				SELECT table_name
				FROM information_schema.tables
				WHERE table_schema = 'public'
				  AND table_type = 'BASE TABLE'
				  AND table_name <> 'flyway_schema_history'
				""", String.class);

		assertThat(tables).containsExactlyInAnyOrder(
				"utilisateur",
				"departement",
				"etudiant",
				"enseignant",
				"annee_universitaire",
				"semestre",
				"groupe",
				"inscription",
				"ue",
				"ressource",
				"coefficient_ue",
				"enseignement",
				"evaluation",
				"note",
				"note_historique",
				"consentement",
				"journal_acces");

		List<String> indexes = jdbcTemplate.queryForList("""
				SELECT indexname
				FROM pg_indexes
				WHERE schemaname = 'public'
				""", String.class);

		assertThat(indexes).contains(
				"idx_enseignant_departement",
				"uq_annee_courante",
				"idx_semestre_annee",
				"idx_groupe_parent",
				"idx_inscription_groupe",
				"idx_coefficient_ue_ressource",
				"idx_enseignement_ressource",
				"idx_evaluation_ressource",
				"idx_evaluation_createur",
				"idx_note_evaluation",
				"idx_note_saisie_par",
				"idx_note_historique_note",
				"idx_journal_acces_utilisateur_date",
				"idx_journal_acces_date");

		List<String> triggers = jdbcTemplate.queryForList("""
				SELECT tgname
				FROM pg_trigger t
				JOIN pg_class c ON c.oid = t.tgrelid
				JOIN pg_namespace n ON n.oid = c.relnamespace
				WHERE n.nspname = 'public'
				  AND NOT t.tgisinternal
				""", String.class);

		assertThat(triggers).containsExactlyInAnyOrder(
				"trg_utilisateur_updated_at",
				"trg_note_updated_at",
				"trg_note_check_max");
	}

	@Test
	void supportsFullDomainGraphWithExpectedDefaults() {
		long studentUserId = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		long teacherUserId = insertUtilisateur("ens1", "ens1@umontpellier.fr", "Martin", "Claire", "ENSEIGNANT");
		long adminUserId = insertUtilisateur("adm1", "adm1@umontpellier.fr", "Durand", "Paul", "ADMIN");

		Map<String, Object> studentUser = jdbcTemplate.queryForMap(
				"SELECT actif, created_at, updated_at FROM utilisateur WHERE id = ?", studentUserId);
		assertThat(studentUser.get("actif")).isEqualTo(true);
		assertThat(studentUser.get("created_at")).isNotNull();
		assertThat(studentUser.get("updated_at")).isNotNull();

		long deptId = insertDepartement("INFO", "Informatique");
		insertEtudiant(studentUserId, "22001234");
		insertEnseignant(teacherUserId, deptId);

		assertThat(jdbcTemplate.queryForObject(
				"SELECT delegue FROM etudiant WHERE utilisateur_id = ?", Boolean.class, studentUserId))
			.isFalse();

		long anneeId = jdbcTemplate.queryForObject("""
				INSERT INTO annee_universitaire (libelle, date_debut, date_fin)
				VALUES ('2026-2027', DATE '2026-09-01', DATE '2027-08-31')
				RETURNING id
				""", Long.class);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT courante FROM annee_universitaire WHERE id = ?", Boolean.class, anneeId))
			.isFalse();

		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long parentGroupeId = insertGroupe(semestreId, "G1", null);
		long childGroupeId = insertGroupe(semestreId, "G1A", parentGroupeId);

		long inscriptionId = jdbcTemplate.queryForObject("""
				INSERT INTO inscription (etudiant_id, groupe_id)
				VALUES (?, ?)
				RETURNING id
				""", Long.class, studentUserId, childGroupeId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT statut FROM inscription WHERE id = ?", String.class, inscriptionId))
			.isEqualTo("INSCRIT");

		long ueId = insertUe(semestreId, "UE1.1", "Réaliser un développement d'application", new BigDecimal("10.0"));
		long ressourceId = insertRessource(semestreId, "R1.01", "Initiation au développement", "RESSOURCE");
		insertRessource(semestreId, "SAE1.01", "Implémentation d'un besoin client", "SAE");
		insertRessource(semestreId, "P1.01", "Portfolio S1", "PORTFOLIO");

		jdbcTemplate.update(
				"INSERT INTO coefficient_ue (ue_id, ressource_id, coefficient) VALUES (?, ?, ?)",
				ueId, ressourceId, new BigDecimal("2.50"));

		jdbcTemplate.update(
				"INSERT INTO enseignement (enseignant_id, ressource_id) VALUES (?, ?)",
				teacherUserId, ressourceId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT responsable FROM enseignement WHERE enseignant_id = ? AND ressource_id = ?",
				Boolean.class, teacherUserId, ressourceId))
			.isFalse();

		long evaluationId = jdbcTemplate.queryForObject("""
				INSERT INTO evaluation (ressource_id, createur_id, libelle, type, date_eval)
				VALUES (?, ?, 'DS1 Algorithmique', 'DS', DATE '2026-11-15')
				RETURNING id
				""", Long.class, ressourceId, teacherUserId);
		Map<String, Object> evaluation = jdbcTemplate.queryForMap(
				"SELECT coefficient, note_max, publiee FROM evaluation WHERE id = ?", evaluationId);
		assertThat((BigDecimal) evaluation.get("coefficient")).isEqualByComparingTo("1.00");
		assertThat((BigDecimal) evaluation.get("note_max")).isEqualByComparingTo("20.00");
		assertThat(evaluation.get("publiee")).isEqualTo(false);

		long noteId = jdbcTemplate.queryForObject("""
				INSERT INTO note (etudiant_id, evaluation_id, valeur, saisie_par)
				VALUES (?, ?, ?, ?)
				RETURNING id
				""", Long.class, studentUserId, evaluationId, new BigDecimal("15.50"), teacherUserId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT statut FROM note WHERE id = ?", String.class, noteId))
			.isEqualTo("NOTE");

		jdbcTemplate.update("""
				INSERT INTO note_historique (note_id, ancienne_valeur, nouvelle_valeur, ancien_statut, nouveau_statut, modifie_par)
				VALUES (?, ?, ?, 'NOTE', 'NOTE', ?)
				""", noteId, new BigDecimal("14.00"), new BigDecimal("15.50"), teacherUserId);

		jdbcTemplate.update(
				"INSERT INTO consentement (utilisateur_id, version_cgu) VALUES (?, '1.0')",
				studentUserId);

		jdbcTemplate.update("""
				INSERT INTO journal_acces (utilisateur_id, action, cible, adresse_ip)
				VALUES (?, 'CONSULT_NOTES', 'semestre:1', CAST('2001:db8::1' AS INET))
				""", adminUserId);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM journal_acces", Integer.class)).isEqualTo(1);
	}

	@Test
	void enforcesUtilisateurAndEtudiantConstraints() {
		long student1 = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		long student2 = insertUtilisateur("etu2", "etu2@umontpellier.fr", "Durand", "Bob", "ETUDIANT");
		insertEtudiant(student1, "22001234");

		assertSqlState(
				() -> insertUtilisateur("badrole", "bad@umontpellier.fr", "Test", "User", "SUPERADMIN"),
				CHECK_VIOLATION);

		assertSqlState(
				() -> insertUtilisateur("etu1", "other@umontpellier.fr", "Dupont", "Alice", "ETUDIANT"),
				UNIQUE_VIOLATION);

		assertSqlState(
				() -> insertUtilisateur("other", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT"),
				UNIQUE_VIOLATION);

		assertSqlState(
				() -> insertEtudiant(student2, "22001234"),
				UNIQUE_VIOLATION);
	}

	@Test
	void enforcesAnneeUniversitaireDateOrderAndSingleCurrentYear() {
		assertSqlState(() -> jdbcTemplate.update("""
				INSERT INTO annee_universitaire (libelle, date_debut, date_fin)
				VALUES ('2025-2025', DATE '2025-09-01', DATE '2025-09-01')
				"""), CHECK_VIOLATION);

		assertSqlState(() -> jdbcTemplate.update("""
				INSERT INTO annee_universitaire (libelle, date_debut, date_fin)
				VALUES ('2025-2024', DATE '2025-09-01', DATE '2024-08-31')
				"""), CHECK_VIOLATION);

		insertAnneeUniversitaire("2024-2025", LocalDate.of(2024, 9, 1), LocalDate.of(2025, 8, 31), false);
		insertAnneeUniversitaire("2025-2026", LocalDate.of(2025, 9, 1), LocalDate.of(2026, 8, 31), false);
		insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);

		assertSqlState(
				() -> insertAnneeUniversitaire("2027-2028", LocalDate.of(2027, 9, 1), LocalDate.of(2028, 8, 31), true),
				UNIQUE_VIOLATION);
	}

	@Test
	void enforcesSemestreNumeroBoundsAndNullsNotDistinctUniqueness() {
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);

		assertSqlState(() -> insertSemestre(deptId, anneeId, 0, null), CHECK_VIOLATION);
		assertSqlState(() -> insertSemestre(deptId, anneeId, 7, null), CHECK_VIOLATION);

		insertSemestre(deptId, anneeId, 1, null);
		assertSqlState(() -> insertSemestre(deptId, anneeId, 1, null), UNIQUE_VIOLATION);

		insertSemestre(deptId, anneeId, 3, "A");
		insertSemestre(deptId, anneeId, 3, "B");
		assertSqlState(() -> insertSemestre(deptId, anneeId, 3, "A"), UNIQUE_VIOLATION);
	}

	@Test
	void enforcesGroupeSelfParentAndUniquenessConstraints() {
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);

		long parentId = insertGroupe(semestreId, "G1", null);
		insertGroupe(semestreId, "G1A", parentId);

		assertSqlState(() -> insertGroupe(semestreId, "G1", null), UNIQUE_VIOLATION);

		assertSqlState(
				() -> jdbcTemplate.update("UPDATE groupe SET groupe_parent_id = id WHERE id = ?", parentId),
				CHECK_VIOLATION);
	}

	@Test
	void enforcesPedagogicalAndConsentementConstraints() {
		long studentId = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		insertEtudiant(studentId, "22001234");
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long groupeId = insertGroupe(semestreId, "G1", null);

		jdbcTemplate.update(
				"INSERT INTO inscription (etudiant_id, groupe_id, statut) VALUES (?, ?, 'INSCRIT')",
				studentId, groupeId);
		assertSqlState(
				() -> jdbcTemplate.update(
						"INSERT INTO inscription (etudiant_id, groupe_id, statut) VALUES (?, ?, 'DEMISSION')",
						studentId, groupeId),
				UNIQUE_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update(
						"UPDATE inscription SET statut = 'EXCLU' WHERE etudiant_id = ? AND groupe_id = ?",
						studentId, groupeId),
				CHECK_VIOLATION);

		long ueId = insertUe(semestreId, "UE1.1", "Compétence 1", BigDecimal.ZERO);
		insertUe(semestreId, "UE1.2", "Compétence 2", null);
		assertSqlState(() -> insertUe(semestreId, "UE1.3", "Invalide", new BigDecimal("-0.5")), CHECK_VIOLATION);
		assertSqlState(() -> insertUe(semestreId, "UE1.1", "Doublon", new BigDecimal("5.0")), UNIQUE_VIOLATION);

		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");
		assertSqlState(() -> insertRessource(semestreId, "R1.02", "Bad", "COURS"), CHECK_VIOLATION);
		assertSqlState(() -> insertRessource(semestreId, "R1.01", "Dup", "RESSOURCE"), UNIQUE_VIOLATION);

		assertSqlState(
				() -> jdbcTemplate.update(
						"INSERT INTO coefficient_ue (ue_id, ressource_id, coefficient) VALUES (?, ?, 0)",
						ueId, ressourceId),
				CHECK_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update(
						"INSERT INTO coefficient_ue (ue_id, ressource_id, coefficient) VALUES (?, ?, -1)",
						ueId, ressourceId),
				CHECK_VIOLATION);

		assertSqlState(
				() -> insertEvaluation(ressourceId, null, "Zero coeff", BigDecimal.ZERO, new BigDecimal("20.00")),
				CHECK_VIOLATION);
		assertSqlState(
				() -> insertEvaluation(ressourceId, null, "Zero max", BigDecimal.ONE, BigDecimal.ZERO),
				CHECK_VIOLATION);

		jdbcTemplate.update("INSERT INTO consentement (utilisateur_id, version_cgu) VALUES (?, '2026.1')", studentId);
		assertSqlState(
				() -> jdbcTemplate.update(
						"INSERT INTO consentement (utilisateur_id, version_cgu) VALUES (?, '2026.1')", studentId),
				UNIQUE_VIOLATION);
	}

	@Test
	void enforcesNoteStatusAndValueConstraints() {
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");
		long eval1 = insertEvaluation(ressourceId, null, "DS1", BigDecimal.ONE, new BigDecimal("20.00"));
		long eval2 = insertEvaluation(ressourceId, null, "DS2", BigDecimal.ONE, new BigDecimal("20.00"));
		long eval3 = insertEvaluation(ressourceId, null, "DS3", BigDecimal.ONE, new BigDecimal("20.00"));
		long eval4 = insertEvaluation(ressourceId, null, "DS4", BigDecimal.ONE, new BigDecimal("20.00"));
		long eval5 = insertEvaluation(ressourceId, null, "DS5", BigDecimal.ONE, new BigDecimal("20.00"));

		long studentId = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		insertEtudiant(studentId, "22001234");

		// Valid NOTE with 0 and NULL, and ABS/ABJ/DISP with NULL
		insertNote(studentId, eval1, BigDecimal.ZERO, "NOTE", null);
		insertNote(studentId, eval2, null, "NOTE", null);
		insertNote(studentId, eval3, null, "ABS", null);
		insertNote(studentId, eval4, null, "ABJ", null);
		insertNote(studentId, eval5, null, "DISP", null);

		// Duplicate (etudiant_id, evaluation_id)
		assertSqlState(
				() -> insertNote(studentId, eval1, new BigDecimal("12.00"), "NOTE", null),
				UNIQUE_VIOLATION);

		long evalInvalid = insertEvaluation(ressourceId, null, "DS6", BigDecimal.ONE, new BigDecimal("20.00"));

		// Negative valeur
		assertSqlState(
				() -> insertNote(studentId, evalInvalid, new BigDecimal("-0.01"), "NOTE", null),
				CHECK_VIOLATION);

		// Invalid statut
		assertSqlState(
				() -> insertNote(studentId, evalInvalid, null, "RETARD", null),
				CHECK_VIOLATION);

		// Non-null valeur when statut is ABS, ABJ, or DISP
		for (String nonNoteStatut : List.of("ABS", "ABJ", "DISP")) {
			assertSqlState(
					() -> insertNote(studentId, evalInvalid, new BigDecimal("10.00"), nonNoteStatut, null),
					CHECK_VIOLATION);
		}
	}

	@Test
	void enforcesNoteMaxTriggerOnInsertAndUpdate() {
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");

		long evalOn10 = insertEvaluation(ressourceId, null, "TP noté sur 10", BigDecimal.ONE, new BigDecimal("10.00"));
		long evalOn20 = insertEvaluation(ressourceId, null, "DS noté sur 20", BigDecimal.ONE, new BigDecimal("20.00"));

		long student1 = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		long student2 = insertUtilisateur("etu2", "etu2@umontpellier.fr", "Durand", "Bob", "ETUDIANT");
		insertEtudiant(student1, "22001234");
		insertEtudiant(student2, "22005678");

		// Boundary value valeur == note_max succeeds
		long noteOn10 = insertNote(student1, evalOn10, new BigDecimal("10.00"), "NOTE", null);

		// INSERT with valeur > note_max is rejected with check_violation (23514)
		assertSqlState(
				() -> insertNote(student2, evalOn10, new BigDecimal("10.01"), "NOTE", null),
				CHECK_VIOLATION);

		// UPDATE of valeur above note_max is rejected with check_violation (23514)
		assertSqlState(
				() -> jdbcTemplate.update("UPDATE note SET valeur = 10.50 WHERE id = ?", noteOn10),
				CHECK_VIOLATION);

		// UPDATE of evaluation_id to an evaluation with a lower note_max is also rejected
		long noteOn20 = insertNote(student2, evalOn20, new BigDecimal("15.00"), "NOTE", null);
		assertSqlState(
				() -> jdbcTemplate.update("UPDATE note SET evaluation_id = ? WHERE id = ?", evalOn10, noteOn20),
				CHECK_VIOLATION);
	}

	@Test
	void updatesUpdatedAtAutomaticallyViaTriggers() {
		Instant oldTimestamp = Instant.parse("2020-01-01T00:00:00Z");

		long studentId = jdbcTemplate.queryForObject("""
				INSERT INTO utilisateur (cas_uid, email, nom, prenom, role, updated_at)
				VALUES ('etu1', 'etu1@umontpellier.fr', 'Dupont', 'Alice', 'ETUDIANT', TIMESTAMPTZ '2020-01-01 00:00:00+00')
				RETURNING id
				""", Long.class);
		insertEtudiant(studentId, "22001234");

		jdbcTemplate.update("UPDATE utilisateur SET nom = 'Dupont-Martin' WHERE id = ?", studentId);
		Instant userUpdatedAt = jdbcTemplate.queryForObject(
				"SELECT updated_at FROM utilisateur WHERE id = ?", Instant.class, studentId);
		assertThat(userUpdatedAt).isAfter(oldTimestamp);

		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");
		long evalId = insertEvaluation(ressourceId, null, "DS1", BigDecimal.ONE, new BigDecimal("20.00"));

		long noteId = jdbcTemplate.queryForObject("""
				INSERT INTO note (etudiant_id, evaluation_id, valeur, updated_at)
				VALUES (?, ?, 12.00, TIMESTAMPTZ '2020-01-01 00:00:00+00')
				RETURNING id
				""", Long.class, studentId, evalId);

		jdbcTemplate.update("UPDATE note SET valeur = 13.50 WHERE id = ?", noteId);
		Instant noteUpdatedAt = jdbcTemplate.queryForObject(
				"SELECT updated_at FROM note WHERE id = ?", Instant.class, noteId);
		assertThat(noteUpdatedAt).isAfter(oldTimestamp);
	}

	@Test
	void enforcesDeleteCascadeAndSetNullPolicies() {
		// Deleting a departement without semestres sets enseignant.departement_id to NULL
		long temporaryDeptId = insertDepartement("TEMP", "Département temporaire");
		long teacherId = insertUtilisateur("ens1", "ens1@umontpellier.fr", "Martin", "Claire", "ENSEIGNANT");
		insertEnseignant(teacherId, temporaryDeptId);

		jdbcTemplate.update("DELETE FROM departement WHERE id = ?", temporaryDeptId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT departement_id FROM enseignant WHERE utilisateur_id = ?", Long.class, teacherId))
			.isNull();

		// Setup references to teacherId across CASCADE and SET NULL tables
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");
		jdbcTemplate.update(
				"INSERT INTO enseignement (enseignant_id, ressource_id, responsable) VALUES (?, ?, true)",
				teacherId, ressourceId);
		jdbcTemplate.update("INSERT INTO consentement (utilisateur_id, version_cgu) VALUES (?, '1.0')", teacherId);

		long studentId = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		insertEtudiant(studentId, "22001234");
		long evalId = insertEvaluation(ressourceId, teacherId, "DS1", BigDecimal.ONE, new BigDecimal("20.00"));
		long noteId = insertNote(studentId, evalId, new BigDecimal("16.00"), "NOTE", teacherId);
		long histId = jdbcTemplate.queryForObject("""
				INSERT INTO note_historique (note_id, ancienne_valeur, nouvelle_valeur, modifie_par)
				VALUES (?, 15.00, 16.00, ?)
				RETURNING id
				""", Long.class, noteId, teacherId);
		long accessLogId = jdbcTemplate.queryForObject("""
				INSERT INTO journal_acces (utilisateur_id, action, adresse_ip)
				VALUES (?, 'LOGIN', CAST('127.0.0.1' AS INET))
				RETURNING id
				""", Long.class, teacherId);

		// Deleting teacher utilisateur cascades to enseignant, enseignement, consentement
		// and sets NULL on evaluation.createur_id, note.saisie_par, note_historique.modifie_par, journal_acces.utilisateur_id
		jdbcTemplate.update("DELETE FROM utilisateur WHERE id = ?", teacherId);

		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM enseignant WHERE utilisateur_id = ?", Integer.class, teacherId))
			.isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM enseignement WHERE enseignant_id = ?", Integer.class, teacherId))
			.isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM consentement WHERE utilisateur_id = ?", Integer.class, teacherId))
			.isZero();

		assertThat(jdbcTemplate.queryForObject(
				"SELECT createur_id FROM evaluation WHERE id = ?", Long.class, evalId))
			.isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT saisie_par FROM note WHERE id = ?", Long.class, noteId))
			.isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT modifie_par FROM note_historique WHERE id = ?", Long.class, histId))
			.isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT utilisateur_id FROM journal_acces WHERE id = ?", Long.class, accessLogId))
			.isNull();

		// Deleting an etudiant utilisateur with no inscriptions or notes cascades to etudiant
		long freeStudentId = insertUtilisateur("etu2", "etu2@umontpellier.fr", "Durand", "Bob", "ETUDIANT");
		insertEtudiant(freeStudentId, "22005678");
		jdbcTemplate.update("DELETE FROM utilisateur WHERE id = ?", freeStudentId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM etudiant WHERE utilisateur_id = ?", Integer.class, freeStudentId))
			.isZero();
	}

	@Test
	void enforcesDeleteRestrictPolicies() {
		long deptId = insertDepartement("INFO", "Informatique");
		long anneeId = insertAnneeUniversitaire("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31), true);
		long semestreId = insertSemestre(deptId, anneeId, 1, null);
		long parentGroupeId = insertGroupe(semestreId, "G1", null);
		long childGroupeId = insertGroupe(semestreId, "G1A", parentGroupeId);
		long ressourceId = insertRessource(semestreId, "R1.01", "Dev", "RESSOURCE");
		long evalId = insertEvaluation(ressourceId, null, "DS1", BigDecimal.ONE, new BigDecimal("20.00"));

		long studentWithNote = insertUtilisateur("etu1", "etu1@umontpellier.fr", "Dupont", "Alice", "ETUDIANT");
		insertEtudiant(studentWithNote, "22001234");
		long noteId = insertNote(studentWithNote, evalId, new BigDecimal("14.00"), "NOTE", null);
		jdbcTemplate.update(
				"INSERT INTO note_historique (note_id, ancienne_valeur, nouvelle_valeur) VALUES (?, 13.00, 14.00)",
				noteId);

		long studentWithInscription = insertUtilisateur("etu2", "etu2@umontpellier.fr", "Durand", "Bob", "ETUDIANT");
		insertEtudiant(studentWithInscription, "22005678");
		jdbcTemplate.update(
				"INSERT INTO inscription (etudiant_id, groupe_id) VALUES (?, ?)",
				studentWithInscription, childGroupeId);

		// Deleting utilisateur cascades to etudiant, which is blocked by RESTRICT on note / inscription
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM utilisateur WHERE id = ?", studentWithNote),
				FOREIGN_KEY_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM utilisateur WHERE id = ?", studentWithInscription),
				FOREIGN_KEY_VIOLATION);

		// Other RESTRICT foreign keys
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM note WHERE id = ?", noteId),
				FOREIGN_KEY_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM evaluation WHERE id = ?", evalId),
				FOREIGN_KEY_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM groupe WHERE id = ?", parentGroupeId),
				FOREIGN_KEY_VIOLATION);
		assertSqlState(
				() -> jdbcTemplate.update("DELETE FROM departement WHERE id = ?", deptId),
				FOREIGN_KEY_VIOLATION);
	}

	private long insertUtilisateur(String casUid, String email, String nom, String prenom, String role) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO utilisateur (cas_uid, email, nom, prenom, role)
				VALUES (?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, casUid, email, nom, prenom, role);
	}

	private void insertEtudiant(long utilisateurId, String numEtudiant) {
		jdbcTemplate.update(
				"INSERT INTO etudiant (utilisateur_id, num_etudiant) VALUES (?, ?)",
				utilisateurId, numEtudiant);
	}

	private void insertEnseignant(long utilisateurId, Long departementId) {
		jdbcTemplate.update(
				"INSERT INTO enseignant (utilisateur_id, departement_id) VALUES (?, ?)",
				utilisateurId, departementId);
	}

	private long insertDepartement(String code, String libelle) {
		return jdbcTemplate.queryForObject(
				"INSERT INTO departement (code, libelle) VALUES (?, ?) RETURNING id",
				Long.class, code, libelle);
	}

	private long insertAnneeUniversitaire(String libelle, LocalDate debut, LocalDate fin, boolean courante) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO annee_universitaire (libelle, date_debut, date_fin, courante)
				VALUES (?, ?, ?, ?)
				RETURNING id
				""", Long.class, libelle, debut, fin, courante);
	}

	private long insertSemestre(long deptId, long anneeId, int numero, String parcours) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO semestre (departement_id, annee_universitaire_id, numero, parcours)
				VALUES (?, ?, ?, ?)
				RETURNING id
				""", Long.class, deptId, anneeId, numero, parcours);
	}

	private long insertGroupe(long semestreId, String nom, Long parentId) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO groupe (semestre_id, nom, groupe_parent_id)
				VALUES (?, ?, ?)
				RETURNING id
				""", Long.class, semestreId, nom, parentId);
	}

	private long insertUe(long semestreId, String code, String libelle, BigDecimal ects) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO ue (semestre_id, code, libelle, ects)
				VALUES (?, ?, ?, ?)
				RETURNING id
				""", Long.class, semestreId, code, libelle, ects);
	}

	private long insertRessource(long semestreId, String code, String libelle, String type) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO ressource (semestre_id, code, libelle, type)
				VALUES (?, ?, ?, ?)
				RETURNING id
				""", Long.class, semestreId, code, libelle, type);
	}

	private long insertEvaluation(
			long ressourceId, Long createurId, String libelle, BigDecimal coefficient, BigDecimal noteMax) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO evaluation (ressource_id, createur_id, libelle, coefficient, note_max)
				VALUES (?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, ressourceId, createurId, libelle, coefficient, noteMax);
	}

	private long insertNote(long etudiantId, long evaluationId, BigDecimal valeur, String statut, Long saisiePar) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO note (etudiant_id, evaluation_id, valeur, statut, saisie_par)
				VALUES (?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, etudiantId, evaluationId, valeur, statut, saisiePar);
	}

	private static void assertSqlState(ThrowingCallable action, String expectedSqlState) {
		assertThatThrownBy(action)
			.isInstanceOf(DataIntegrityViolationException.class)
			.satisfies(ex -> {
				SQLException sqlException = findSqlException(ex);
				assertThat((Throwable) sqlException)
					.as("Expected a SQLException cause with SQLSTATE %s", expectedSqlState)
					.isNotNull();
				assertThat(sqlException.getSQLState()).isEqualTo(expectedSqlState);
			});
	}

	private static SQLException findSqlException(Throwable throwable) {
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof SQLException sqlException) {
				return sqlException;
			}
			current = current.getCause();
		}
		return null;
	}

}
