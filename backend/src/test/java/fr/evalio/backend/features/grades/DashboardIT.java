package fr.evalio.backend.features.grades;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.sync.SyncReport;
import fr.evalio.backend.features.sync.SyncService;
import fr.evalio.backend.features.sync.SyncStatus;
import fr.evalio.backend.features.sync.SyncTrigger;
import fr.evalio.backend.support.AbstractMeIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/dashboard} de bout en bout (vraie base, vraie sécurité, horloge figée au 2026-11-15 par
 * {@link AbstractMeIT}).
 *
 * <p>
 * Jeu de données (semestre {@link #semesterShared}, A et B inscrits ; seul A a des notes) :
 * <ul>
 * <li>UE1 (officielle 9,50), UE2 (8,00), UE3 (12,00) ;</li>
 * <li>R1.01 : coefficient 2 dans UE1 et 1 dans UE2 (poids 3), deux notes (10 vue le 5 novembre, 20 vue le
 * 12 novembre) et une évaluation en attente ; R1.02 : coefficient 1 dans UE3 (poids 1), une note de 8 vue le
 * 12 novembre ;</li>
 * <li>une note de B sur la même évaluation, et une note de A dans {@link #semesterOnlyA} : ni l'une ni l'autre ne
 * doit apparaître chez A pour le semestre S1.</li>
 * </ul>
 */
class DashboardIT extends AbstractMeIT {

	private static final String PATH = "/api/me/dashboard";

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private SyncService syncService;

	private UUID ue1;

	private UUID ue2;

	private UUID ue3;

	private UUID r101;

	private UUID r102;

	private UUID evalTen;

	private UUID evalTwenty;

	private UUID evalEight;

	@BeforeEach
	void seedDashboard() {
		ue1 = insertUe(semesterShared, "UE1", "Réaliser", 1);
		ue2 = insertUe(semesterShared, "UE2", "Optimiser", 2);
		ue3 = insertUe(semesterShared, "UE3", "Administrer", 3);
		r101 = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		setModuleCoefficient(r101, ue1, "2");
		setModuleCoefficient(r101, ue2, "1");
		r102 = insertModule(semesterShared, "R1.02", "Interfaces web", "RESSOURCE", 2);
		setModuleCoefficient(r102, ue3, "1");

		evalTen = insertEvaluation(r101, "Premier contrôle", "DS", LocalDate.of(2026, 11, 4), "1");
		insertGrade(a, evalTen, "NOTE", "10", NOW.minus(Duration.ofDays(10)));
		evalTwenty = insertEvaluation(r101, "Second contrôle", "TP", LocalDate.of(2026, 11, 11), "1");
		insertGrade(a, evalTwenty, "NOTE", "20", NOW.minus(Duration.ofDays(3)));
		insertGrade(b, evalTwenty, "NOTE", "3", NOW.minus(Duration.ofDays(3)));
		insertGrade(a, insertEvaluation(r101, "Pas encore noté", "TP", LocalDate.of(2026, 12, 1), "1"), "ATT", null,
				NOW.minus(Duration.ofHours(1)));
		evalEight = insertEvaluation(r102, "Contrôle web", "DS", null, "1"); // sans date : la date de vue la remplace
		insertGrade(a, evalEight, "NOTE", "8", NOW.minus(Duration.ofDays(3)));

		UUID moduleOtherSemester = insertModule(semesterOnlyA, "R2.01", "Autre semestre", "RESSOURCE", 1);
		insertGrade(a, insertEvaluation(moduleOtherSemester, "Hors semestre", "TP", LocalDate.of(2026, 11, 10), "1"),
				"NOTE", "19", NOW.minus(Duration.ofDays(1)));

		insertUeAverage(a, semesterShared, ue1, "9.50");
		insertUeAverage(a, semesterShared, ue2, "8.00");
		insertUeAverage(a, semesterShared, ue3, "12.00");
		insertSemesterAverage(a, semesterShared, "10.25");
		setPreviousLogin(a, NOW.minus(Duration.ofDays(5))); // nouvelles : vues après le 10 novembre
	}

	// --- contenu --------------------------------------------------------------------------------------------------

	@Test
	void composesTheWholeHomePage() throws Exception {
		insertSyncRun("SUCCESS", NOW.minus(Duration.ofHours(2)));

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", aMapWithSize(8)))
			.andExpect(jsonPath("$.semester.id").value(semesterShared.toString()))
			.andExpect(jsonPath("$.semester.code").value("S1"))
			.andExpect(jsonPath("$.semester.isCurrent").value(true))
			.andExpect(jsonPath("$.overallAverage").value(10.25))
			.andExpect(jsonPath("$.source").value("SCODOC"))
			.andExpect(jsonPath("$.lastSyncAt").value("2026-11-15T08:00:00Z"))
			// Les UE sont celles de GET /api/me/ues : moyenne officielle, statut ; des évaluations sont en attente.
			.andExpect(jsonPath("$.ueAverages[*].code").value(contains("UE1", "UE2", "UE3")))
			.andExpect(jsonPath("$.ueAverages[0].average").value(9.5))
			.andExpect(jsonPath("$.ueAverages[0].status").value("non_validee"))
			.andExpect(jsonPath("$.ueAverages[2].status").value("validee"))
			// Attention : UE1 (9,50) est plus proche de 10 que UE2 (8,00) ; UE3 est validée.
			.andExpect(jsonPath("$.attention.ueId").value(ue1.toString()))
			.andExpect(jsonPath("$.attention.ueCode").value("UE1"))
			.andExpect(jsonPath("$.attention.pointsMissing").value(0.5))
			// Évolution : 5 nov. R1.01 = 10 → 10,00 ; 12 nov. R1.01 = 15 (poids 3), R1.02 = 8 (poids 1) → 13,25.
			.andExpect(jsonPath("$.evolution", hasSize(2)))
			.andExpect(jsonPath("$.evolution[0].date").value("2026-11-05"))
			.andExpect(jsonPath("$.evolution[0].average").value(10.0))
			.andExpect(jsonPath("$.evolution[1].date").value("2026-11-12"))
			.andExpect(jsonPath("$.evolution[1].average").value(13.25));
	}

	@Test
	void recentGradesAreTheStudentsOwnAndNewestFirst() throws Exception {
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			// Ni la note en attente (ATT), ni celle de B, ni celle de l'autre semestre. Les deux notes du 12 novembre
			// (même instant) sont départagées par date d'évaluation décroissante, sans date en dernier.
			.andExpect(jsonPath("$.recentGrades", hasSize(3)))
			.andExpect(jsonPath("$.recentGrades[*].evaluationTitle")
				.value(contains("Second contrôle", "Contrôle web", "Premier contrôle")))
			.andExpect(jsonPath("$.recentGrades[0]", aMapWithSize(9)))
			.andExpect(jsonPath("$.recentGrades[0].evaluationId").value(evalTwenty.toString()))
			.andExpect(jsonPath("$.recentGrades[0].moduleId").value(r101.toString()))
			.andExpect(jsonPath("$.recentGrades[0].moduleCode").value("R1.01"))
			.andExpect(jsonPath("$.recentGrades[0].moduleTitle").value("Initiation au développement"))
			.andExpect(jsonPath("$.recentGrades[0].type").value("TP"))
			.andExpect(jsonPath("$.recentGrades[0].date").value("2026-11-11"))
			.andExpect(jsonPath("$.recentGrades[0].grade.status").value("NOTE"))
			.andExpect(jsonPath("$.recentGrades[0].grade.score").value(20))
			.andExpect(jsonPath("$.recentGrades[0].grade.maxScore").value(20))
			// Sans date d'évaluation : le jour où la note a été vue (12 novembre).
			.andExpect(jsonPath("$.recentGrades[1].date").value("2026-11-12"))
			.andExpect(jsonPath("$.recentGrades[2].date").value("2026-11-04"));
	}

	@Test
	void isNewFollowsThePreviousLogin() throws Exception {
		// Connexion précédente le 10 novembre : les notes vues le 12 sont nouvelles, celle du 5 ne l'est pas.
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.recentGrades[0].isNew").value(true))
			.andExpect(jsonPath("$.recentGrades[1].isNew").value(true))
			.andExpect(jsonPath("$.recentGrades[2].isNew").value(false));

		// Une absence injustifiée est nouvelle aussi ; une absence justifiée et une dispense ne le sont jamais.
		insertGrade(a, insertEvaluation(r102, "Oral absent", "TP", LocalDate.of(2026, 11, 13), "1"), "ABS", null,
				NOW.minus(Duration.ofDays(1)));
		insertGrade(a, insertEvaluation(r102, "Oral justifié", "TP", LocalDate.of(2026, 11, 13), "1"), "ABJ", null,
				NOW.minus(Duration.ofHours(5)));
		insertGrade(a, insertEvaluation(r102, "Oral dispensé", "TP", LocalDate.of(2026, 11, 13), "1"), "DISP", null,
				NOW.minus(Duration.ofHours(4)));
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.recentGrades[*].grade.status").value(contains("DISP", "ABJ", "ABS", "NOTE", "NOTE",
					"NOTE")))
			.andExpect(jsonPath("$.recentGrades[*].isNew").value(contains(false, false, true, true, true, false)));

		// À la première connexion : les 7 derniers jours de l'horloge (depuis le 8 novembre).
		setPreviousLogin(a, null);
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.recentGrades[*].isNew").value(contains(false, false, true, true, true, false)));
	}

	@Test
	void keepsTheTenMostRecentGradesOnly() throws Exception {
		for (int i = 0; i < 12; i++) {
			UUID evaluation = insertEvaluation(r102, "Extra " + i, "TP", LocalDate.of(2026, 11, 14), "1");
			insertGrade(a, evaluation, "NOTE", "14", NOW.minus(Duration.ofMinutes(i + 1)));
		}

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recentGrades", hasSize(10)))
			.andExpect(jsonPath("$.recentGrades[0].evaluationTitle").value("Extra 0"))
			.andExpect(jsonPath("$.recentGrades[9].evaluationTitle").value("Extra 9"));
	}

	@Test
	void studentWithoutAnyDataGetsAnEmptyButValidDashboard() throws Exception {
		// B est inscrit au semestre mais n'a ni moyenne officielle ni synchronisation : tout est vide ou null.
		mockMvc.perform(dashboardOf(semesterOnlyB).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", aMapWithSize(8)))
			.andExpect(jsonPath("$.semester.code").value("S3"))
			.andExpect(jsonPath("$.overallAverage").value(nullValue()))
			.andExpect(jsonPath("$.ueAverages", empty()))
			.andExpect(jsonPath("$.recentGrades", empty()))
			.andExpect(jsonPath("$.evolution", empty()))
			.andExpect(jsonPath("$.attention").value(nullValue()))
			.andExpect(jsonPath("$.source").value("SCODOC"));
	}

	@Test
	void overallAverageIsTheOfficialOneOnlyAndNeverRecomputed() throws Exception {
		// B voit le semestre partagé sans moyenne officielle : null, même si A en a une (isolation) ; les notes
		// locales ne servent jamais à reconstituer la moyenne générale.
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.overallAverage").value(nullValue()))
			.andExpect(jsonPath("$.ueAverages[*].average").value(contains(nullValue(), nullValue(), nullValue())))
			.andExpect(jsonPath("$.ueAverages[*].status").value(contains("en_cours", "en_cours", "en_cours")))
			.andExpect(jsonPath("$.attention").value(nullValue()))
			.andExpect(jsonPath("$.recentGrades", hasSize(1)))
			.andExpect(jsonPath("$.recentGrades[0].grade.score").value(3));
	}

	// --- attention -------------------------------------------------------------------------------------------------

	@Test
	void attentionIsNullWhenEveryUeIsAtTenOrMore() throws Exception {
		jdbc.sql("update official_average set value = 11 where scope = 'UE' and student_id = :s")
			.param("s", a.studentId())
			.update();

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.attention").value(nullValue()));
	}

	@Test
	void attentionSkipsUesWithoutAnAverage() throws Exception {
		jdbc.sql("delete from official_average where scope = 'UE' and student_id = :s and ue_id <> :ue")
			.param("s", a.studentId())
			.param("ue", ue2)
			.update();

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.attention.ueCode").value("UE2"))
			.andExpect(jsonPath("$.attention.pointsMissing").value(2.0));
	}

	// --- lastSyncAt ------------------------------------------------------------------------------------------------

	@Test
	void lastSyncAtIsNullBeforeAnySync() throws Exception {
		// Le champ est présent avec la valeur null : types.ts doit le typer « string | null ».
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lastSyncAt").value(nullValue()))
			.andExpect(content().string(org.hamcrest.Matchers.containsString("\"lastSyncAt\":null")));
	}

	@Test
	void lastSyncAtIsTheEndOfTheLatestSuccessfulOrPartialRun() throws Exception {
		insertSyncRun("SUCCESS", NOW.minus(Duration.ofDays(2)));
		insertSyncRun("PARTIAL", NOW.minus(Duration.ofDays(1)));
		insertSyncRun("FAILED", NOW.minus(Duration.ofHours(1)));

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.lastSyncAt").value("2026-11-14T10:00:00Z"));
	}

	@Test
	void lastSyncAtIgnoresRunsThatNeverSucceeded() throws Exception {
		insertSyncRun("FAILED", NOW.minus(Duration.ofHours(1)));

		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$.lastSyncAt").value(nullValue()));
	}

	// --- isolation et erreurs --------------------------------------------------------------------------------------

	@Test
	void otherSemesterGives404() throws Exception {
		// Semestre d'un autre étudiant, semestre sans inscrit, semestre inconnu : même réponse, rien ne fuit.
		for (UUID semester : List.of(semesterOnlyB, semesterNobody, UUID.randomUUID())) {
			mockMvc.perform(dashboardOf(semester).with(asStudent(a)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.detail").value("Semestre introuvable."));
		}
		// Un étudiant sans aucune inscription n'a accès à aucun semestre.
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(c))).andExpect(status().isNotFound());
	}

	@Test
	void eachStudentSeesOnlyTheirOwnDashboard() throws Exception {
		mockMvc.perform(dashboardOf(semesterOnlyA).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recentGrades", hasSize(1)))
			.andExpect(jsonPath("$.recentGrades[0].evaluationTitle").value("Hors semestre"));
		mockMvc.perform(dashboardOf(semesterOnlyA).with(asStudent(b))).andExpect(status().isNotFound());
	}

	@Test
	void badRequestsAndAuthentication() throws Exception {
		mockMvc.perform(get(PATH).with(asStudent(a))).andExpect(status().isBadRequest());
		mockMvc.perform(get(PATH).param("semesterId", "pas-un-uuid").with(asStudent(a)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(dashboardOf(semesterShared)).andExpect(status().isUnauthorized());
		mockMvc.perform(dashboardOf(semesterShared).with(asStudent(unlinked)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	// --- ETag ------------------------------------------------------------------------------------------------------

	@Test
	void answersWithAnEtagAndALocalCacheThatRevalidates() throws Exception {
		MvcResult result = mockMvc.perform(dashboardOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.ETAG, org.hamcrest.Matchers.matchesPattern("\"[0-9a-f]{32}\"")))
			// no-cache + private : le navigateur garde la réponse mais la revalide toujours ; pas de no-store.
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
			.andReturn();

		String etag = result.getResponse().getHeader(HttpHeaders.ETAG);
		mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, etag).with(asStudent(a)))
			.andExpect(status().isNotModified())
			.andExpect(header().string(HttpHeaders.ETAG, etag))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
			.andExpect(content().string(""));
		// Forme faible, liste de valeurs, joker.
		for (String candidate : List.of("W/" + etag, "\"autre\", " + etag, "*")) {
			mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, candidate).with(asStudent(a)))
				.andExpect(status().isNotModified());
		}
		mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, "\"autre\"").with(asStudent(a)))
			.andExpect(status().isOk());
	}

	@Test
	void etagChangesWithTheLastSyncNotWithTheClockOfTheRequest() throws Exception {
		String before = etagOf(semesterShared, a);
		assertThat(etagOf(semesterShared, a)).isEqualTo(before);

		insertSyncRun("SUCCESS", NOW.minus(Duration.ofMinutes(5)));
		String after = etagOf(semesterShared, a);
		assertThat(after).isNotEqualTo(before);
		// Un run en échec ou en cours ne change rien : le contenu n'est pas garanti cohérent.
		insertSyncRun("FAILED", NOW.minus(Duration.ofMinutes(1)));
		assertThat(etagOf(semesterShared, a)).isEqualTo(after);

		// Un 304 périmé n'est plus possible : l'ancien ETag redonne un 200 avec le nouveau.
		mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, before).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.ETAG, after))
			.andExpect(jsonPath("$.lastSyncAt").value("2026-11-15T09:55:00Z"));
	}

	@Test
	void etagIsSpecificToTheStudentTheSemesterAndTheNewBadges() throws Exception {
		String etagA = etagOf(semesterShared, a);
		// Même URL, autre compte : jamais le même ETag (un cache partagé ne doit pas valider le tableau de bord d'autrui).
		assertThat(etagOf(semesterShared, b)).isNotEqualTo(etagA);
		assertThat(etagOf(semesterOnlyA, a)).isNotEqualTo(etagA);
		// Nouvelle connexion : les badges « Nouveau » repartent à zéro sans synchronisation.
		setPreviousLogin(a, NOW.minus(Duration.ofHours(1)));
		assertThat(etagOf(semesterShared, a)).isNotEqualTo(etagA);
	}

	@Test
	void notModifiedStillChecksTheSemesterAndTheAccount() throws Exception {
		String etag = etagOf(semesterShared, a);
		// Même avec un ETag valide pour un autre compte, un semestre qui n'est pas à soi reste un 404.
		mockMvc.perform(dashboardOf(semesterOnlyB).header(HttpHeaders.IF_NONE_MATCH, etag).with(asStudent(a)))
			.andExpect(status().isNotFound());
		mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, etag)).andExpect(status().isUnauthorized());
	}

	// --- requêtes --------------------------------------------------------------------------------------------------

	@Test
	void dashboardDoesNotGrowWithTheNumberOfUesModulesOrGrades() throws Exception {
		Statistics statistics = statistics();
		long before = countStatements(statistics, dashboardOf(semesterShared));
		addUesModulesAndGrades(10);

		long after = countStatements(statistics, dashboardOf(semesterShared));

		// Le nombre de requêtes ne dépend ni du nombre d'UE, de modules ni de notes : pas de N+1.
		assertThat(after).isEqualTo(before);
		// compte + semestres de l'étudiant + dernier run + connexion précédente + UE + coefficients + évaluations et
		// notes + moyennes officielles + notes récentes.
		assertThat(after).isLessThan(10).isEqualTo(9);
	}

	@Test
	void notModifiedAnswerNeedsFourStatementsAndLoadsNoGrade() throws Exception {
		String etag = etagOf(semesterShared, a);
		Statistics statistics = statistics();
		statistics.clear();

		mockMvc.perform(dashboardOf(semesterShared).header(HttpHeaders.IF_NONE_MATCH, etag).with(asStudent(a)))
			.andExpect(status().isNotModified());

		// compte + semestres de l'étudiant + dernier run + connexion précédente.
		assertThat(statistics.getPrepareStatementCount()).isEqualTo(4);
	}

	// --- bout en bout sur les données mock -------------------------------------------------------------------------

	/**
	 * Synchronisation avec {@code MockGradesSource} (les données des maquettes), puis tableau de bord de Camille Martin :
	 * ce que montre {@code docs/design.md} (moyenne 12,37, « 5 sur 6 UE », cap à franchir en UE1.3 avec 0,58 point,
	 * « Mis à jour le … »). Voir la description de la PR pour la comparaison complète.
	 */
	@Test
	void camilleDashboardMatchesMockups() throws Exception {
		Account camille = syncMockDataAndLinkCamille();
		UUID s1 = jdbc.sql("select id from semester where code = 'S1'").query(UUID.class).single();

		MvcResult result = mockMvc.perform(dashboardOf(s1).with(asStudent(camille)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.semester.code").value("S1"))
			.andExpect(jsonPath("$.semester.academicYear").value("2026-2027"))
			.andExpect(jsonPath("$.semester.isCurrent").value(true))
			// Maquettes : « Moyenne du semestre 12,37/20 ».
			.andExpect(jsonPath("$.overallAverage").value(12.37))
			// Maquettes : « 5 sur 6 UE » à 10/20 ou plus.
			.andExpect(jsonPath("$.ueAverages", hasSize(6)))
			.andExpect(jsonPath("$.ueAverages[*].code").value(contains("UE1.1", "UE1.2", "UE1.3", "UE1.4", "UE1.5", "UE1.6")))
			// Maquettes : « Un cap à franchir en UE1.3 », « 0,58 point à gagner ».
			.andExpect(jsonPath("$.attention.ueCode").value("UE1.3"))
			.andExpect(jsonPath("$.attention.pointsMissing").value(0.58))
			// Maquettes : « Mis à jour le … » : la synchronisation que ce test vient de lancer (horloge figée).
			.andExpect(jsonPath("$.lastSyncAt").value("2026-11-15T10:00:00Z"))
			.andExpect(jsonPath("$.source").value("SCODOC"))
			.andExpect(jsonPath("$.recentGrades", hasSize(lessThanOrEqualTo(10))))
			// Maquettes : R1.03 (20/11), R1.01 (19/11), R1.05 (17/11), SAÉ1.01 (14/11) : toutes les notes du mock sont vues
			// au même instant (une seule synchronisation), donc départagées par date d'évaluation décroissante.
			.andExpect(jsonPath("$.recentGrades[*].moduleCode").value(org.hamcrest.Matchers.hasItems("R1.03", "R1.01", "R1.05", "SAÉ1.01")))
			.andExpect(jsonPath("$.recentGrades[0].evaluationTitle").value("Représentation des données"))
			.andExpect(jsonPath("$.recentGrades[0].date").value("2026-11-20"))
			.andExpect(jsonPath("$.recentGrades[0].grade.score").value(18))
			// Rien n'a été vu avant : toutes les notes sont « nouvelles » (les maquettes n'en montrent que deux).
			.andExpect(jsonPath("$.recentGrades[0].isNew").value(true))
			// Une synchronisation = un seul jour de publication = un seul point : moyenne rejouée sur les notes, pas la
			// courbe de septembre à novembre des maquettes, et pas la moyenne officielle de 12,37.
			.andExpect(jsonPath("$.evolution", hasSize(1)))
			.andExpect(jsonPath("$.evolution[0].average").value(11.84))
			.andReturn();

		String json = result.getResponse().getContentAsString();
		List<Number> averages = JsonPath.read(json, "$.ueAverages[*].average");
		assertThat(averages.stream().filter(average -> average.doubleValue() >= 10)).hasSize(5);
		assertThat(averages.get(2).doubleValue()).isEqualTo(9.42);
		List<String> recentIds = JsonPath.read(json, "$.recentGrades[*].evaluationId");
		assertThat(recentIds).doesNotHaveDuplicates();
		// Les notes de Camille et d'elle seule : sa liste est bornée à 10, et ses notes du mock sont plus nombreuses.
		Integer published = jdbc
			.sql("select count(*) from grade g join evaluation e on e.id = g.evaluation_id join module m on m.id = e.module_id "
					+ "where g.student_id = :s and g.status <> 'ATT' and m.semester_id = :sem")
			.param("s", camille.studentId())
			.param("sem", s1)
			.query(Integer.class)
			.single();
		assertThat(recentIds).hasSize(Math.min(10, published));
	}

	@Test
	void camilleOtherSemesterHasNoMarksButIsReachable() throws Exception {
		Account camille = syncMockDataAndLinkCamille();
		UUID s2 = jdbc.sql("select id from semester where code = 'S2'").query(UUID.class).single();

		mockMvc.perform(dashboardOf(s2).with(asStudent(camille)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.semester.code").value("S2"))
			.andExpect(jsonPath("$.semester.isCurrent").value(false))
			.andExpect(jsonPath("$.overallAverage").value(nullValue()))
			.andExpect(jsonPath("$.recentGrades", empty()))
			.andExpect(jsonPath("$.attention").value(nullValue()));
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	private Account syncMockDataAndLinkCamille() {
		// Le jeu A/B d'AbstractMeIT et les données mock se partagent des codes de semestre : on repart d'une base vide.
		resetDatabase();
		SyncReport report = syncService.run(SyncTrigger.MANUAL, "dashboard-it");
		assertThat(report.status()).isEqualTo(SyncStatus.SUCCESS);
		UUID studentId = jdbc.sql("select id from student where scodoc_etudid = 990001").query(UUID.class).single();
		UUID userId = jdbc.sql("""
				insert into app_user (cas_uid, student_id, role, last_login_at)
				values ('cas-camille-test', :student, 'STUDENT', now()) returning id""")
			.param("student", studentId)
			.query(UUID.class)
			.single();
		return new Account(userId, studentId, EvalioPrincipal.of(userId, studentId, "camille-test", false));
	}

	private void insertSemesterAverage(Account account, UUID semester, String value) {
		jdbc.sql("""
				insert into official_average (student_id, semester_id, scope, value)
				values (:s, :sem, 'SEMESTER', :value)""")
			.param("s", account.studentId())
			.param("sem", semester)
			.param("value", new java.math.BigDecimal(value))
			.update();
	}

	private void insertSyncRun(String status, Instant finishedAt) {
		jdbc.sql("""
				insert into sync_run (trigger, status, started_at, finished_at, students, grades_upserted, errors)
				values ('SCHEDULED', :status, :started, :finished, 0, 0, 0)""")
			.param("status", status)
			.param("started", java.sql.Timestamp.from(finishedAt.minusSeconds(60)))
			.param("finished", java.sql.Timestamp.from(finishedAt))
			.update();
	}

	private void addUesModulesAndGrades(int count) {
		for (int i = 0; i < count; i++) {
			UUID ue = insertUe(semesterShared, "UE9." + i, "Extra " + i, 10 + i);
			UUID module = insertModule(semesterShared, "R9." + i, "Extra " + i, "RESSOURCE", 10 + i);
			setModuleCoefficient(module, ue, "2");
			setModuleCoefficient(module, ue1, "1");
			insertUeAverage(a, semesterShared, ue, "7.50");
			insertGrade(a, insertEvaluation(module, "Contrôle " + i, "DS", LocalDate.of(2026, 11, 1), "1"), "NOTE",
					"12", NOW.minus(Duration.ofDays(i + 1)));
			insertGrade(a, insertEvaluation(module, "TP " + i, "TP", LocalDate.of(2026, 11, 2), "1"), "NOTE", "9",
					NOW.minus(Duration.ofDays(i + 1)));
		}
	}

	private static MockHttpServletRequestBuilder dashboardOf(UUID semester) {
		return get(PATH).param("semesterId", semester.toString());
	}

	private String etagOf(UUID semester, Account account) throws Exception {
		return mockMvc.perform(dashboardOf(semester).with(asStudent(account)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getHeader(HttpHeaders.ETAG);
	}

	private Statistics statistics() {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		return statistics;
	}

	private long countStatements(Statistics statistics, MockHttpServletRequestBuilder request) throws Exception {
		statistics.clear();
		mockMvc.perform(request.with(asStudent(a))).andExpect(status().isOk());
		return statistics.getPrepareStatementCount();
	}

}
