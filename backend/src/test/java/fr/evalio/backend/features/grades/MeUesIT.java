package fr.evalio.backend.features.grades;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.support.AbstractMeIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/ues} et {@code /api/me/ues/{ueId}} de bout en bout (vraie base, vraie sécurité, horloge figée au
 * 2026-11-15 par {@link AbstractMeIT} : pas de {@code @TestConfiguration} d'horloge ici, ce serait un second contexte).
 *
 * <p>
 * Jeu de données (semestre {@link #semesterShared}, A et B inscrits ; seul A a des notes et des moyennes) :
 * <ul>
 * <li>UE1.1 (moyenne officielle 12,15, incomplète : des évaluations sont en attente) : R1.01 (coef 6),
 * R1.03 (6, exemple de {@code docs/calcul-moyennes.md}, moyenne 9,40, 10,20 dans l'UE), SAÉ1.01 (6, 14,25) ;</li>
 * <li>UE1.2 (8,00 : non validée) : R1.01 (coef 2), R1.03 (1), R1.02 (4, une dispense et une ABJ) ;</li>
 * <li>UE1.3 : aucun module, aucune moyenne ; UE1.4 (14,10, complète : validée) : R1.05 (4, tout noté).</li>
 * </ul>
 */
class MeUesIT extends AbstractMeIT {

	private static final String PATH = "/api/me/ues";

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private UUID ue1;

	private UUID ue2;

	private UUID ue3;

	private UUID ue4;

	private UUID r101;

	private UUID r102;

	private UUID r103;

	private UUID r105;

	private UUID sae101;

	private UUID evalToday;

	private UUID evalUndated;

	private UUID evalSynthese;

	private UUID evalSoutenance;

	@BeforeEach
	void seedUes() {
		ue1 = insertUe(semesterShared, "UE1.1", "Réaliser", 1);
		ue2 = insertUe(semesterShared, "UE1.2", "Optimiser", 2);
		ue3 = insertUe(semesterShared, "UE1.3", "Administrer", 3);
		ue4 = insertUe(semesterShared, "UE1.4", "Gérer des données", 4);

		// R1.01 : 6 dans l'UE1.1, 2 dans l'UE1.2. Quatre évaluations de coef 1 (poids 0,25 chacune).
		r101 = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		setModuleCoefficient(r101, ue1, "6");
		setModuleCoefficient(r101, ue2, "2");
		evalToday = insertEvaluation(r101, "Contrôle du jour", "DS", TODAY, "1"); // sans note : à venir (aujourd'hui)
		UUID evalYesterday = insertEvaluation(r101, "Contrôle d'hier", "DS", TODAY.minusDays(1), "1");
		insertGrade(a, evalYesterday, "ATT", null, NOW.minus(Duration.ofDays(2))); // en attente mais passée
		evalUndated = insertEvaluation(r101, "Sans date", "TP", null, "1"); // sans note ni date : jamais à venir
		UUID evalGradedFuture = insertEvaluation(r101, "Déjà noté", "TP", LocalDate.of(2026, 11, 20), "1");
		insertGrade(a, evalGradedFuture, "NOTE", "12", NOW.minus(Duration.ofDays(1))); // noté : pas à venir

		// R1.03 : exemple de docs/calcul-moyennes.md, 9,40 (4 comptées sur 6, dont une ABS).
		r103 = insertModule(semesterShared, "R1.03", "Architecture des ordinateurs", "RESSOURCE", 2);
		setModuleCoefficient(r103, ue1, "6");
		setModuleCoefficient(r103, ue2, "1");
		insertGrade(a, insertEvaluation(r103, "Représentation des données", "TP", LocalDate.of(2026, 11, 12), "1"),
				"NOTE", "18", NOW.minus(Duration.ofDays(1)));
		insertGrade(a, insertEvaluation(r103, "Architecture et processeur", "DS", LocalDate.of(2026, 11, 5), "1"),
				"NOTE", "11", NOW.minus(Duration.ofDays(30)));
		insertGrade(a, insertEvaluation(r103, "Logique combinatoire", "TP", LocalDate.of(2026, 10, 29), "2"), "NOTE",
				"9", NOW.minus(Duration.ofDays(30)));
		insertGrade(a, insertEvaluation(r103, "Assembleur : prise en main", "TP", LocalDate.of(2026, 10, 22), "1"),
				"ABS", null, NOW.minus(Duration.ofDays(30)));
		insertGrade(a, insertEvaluation(r103, "Organisation de la mémoire", "TP", LocalDate.of(2026, 10, 15), "1"),
				"ABJ", null, NOW.minus(Duration.ofDays(1)));
		evalSynthese = insertEvaluation(r103, "Synthèse du semestre", "DS", LocalDate.of(2026, 12, 8), "3");
		insertGrade(a, evalSynthese, "ATT", null, NOW.minus(Duration.ofHours(1)));

		// SAÉ1.01 : un livrable noté, une soutenance future qui n'a pas encore de ligne de note (poids 0,5).
		sae101 = insertModule(semesterShared, "SAÉ1.01", "Implémentation d'un besoin client", "SAE", 3);
		setModuleCoefficient(sae101, ue1, "6");
		insertGrade(a, insertEvaluation(sae101, "Livrable", "Projet", LocalDate.of(2026, 11, 8), "1"), "NOTE", "14.25",
				NOW.minus(Duration.ofDays(20)));
		evalSoutenance = insertEvaluation(sae101, "Soutenance finale", "Soutenance", LocalDate.of(2026, 12, 15), "1");

		// R1.02 : une dispense (passée) et une ABJ future : ni l'une ni l'autre n'est « à venir » ni « en attente ».
		r102 = insertModule(semesterShared, "R1.02", "Développement d'interfaces web", "RESSOURCE", 4);
		setModuleCoefficient(r102, ue2, "4");
		insertGrade(a, insertEvaluation(r102, "Oral dispensé", "TP", LocalDate.of(2026, 11, 2), "1"), "DISP", null,
				NOW.minus(Duration.ofDays(20)));
		insertGrade(a, insertEvaluation(r102, "Oral rattrapé", "TP", LocalDate.of(2026, 12, 1), "1"), "ABJ", null,
				NOW.minus(Duration.ofDays(2)));

		// R1.05 : tout est noté, UE1.4 complète.
		r105 = insertModule(semesterShared, "R1.05", "Bases de données", "RESSOURCE", 5);
		setModuleCoefficient(r105, ue4, "4");
		insertGrade(a, insertEvaluation(r105, "Requêtes SQL", "TP", LocalDate.of(2026, 11, 3), "1"), "NOTE", "14.1",
				NOW.minus(Duration.ofDays(10)));

		// Moyennes officielles de A. 218,70 ÷ 18 = 12,15 : (12 × 6 + 10,20 × 6 + 14,25 × 6) ÷ 18.
		insertUeAverage(a, semesterShared, ue1, "12.15");
		insertUeAverage(a, semesterShared, ue2, "8.00");
		insertUeAverage(a, semesterShared, ue4, "14.10");
		insertModuleInUeAverage(a, semesterShared, ue1, r103, "10.20");
	}

	// --- liste ---------------------------------------------------------------------------------------------------

	@Test
	void listGivesStatusForEachUe() throws Exception {
		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(4)))
			// Dans l'ordre du programme.
			.andExpect(jsonPath("$[*].code").value(contains("UE1.1", "UE1.2", "UE1.3", "UE1.4")))
			// UE1.1 : >= 10 mais des évaluations sont en attente : en cours.
			.andExpect(jsonPath("$[0]", aMapWithSize(6)))
			.andExpect(jsonPath("$[0].id").value(ue1.toString()))
			.andExpect(jsonPath("$[0].title").value("Réaliser"))
			.andExpect(jsonPath("$[0].average").value(12.15))
			.andExpect(jsonPath("$[0].status").value("en_cours"))
			.andExpect(jsonPath("$[0].ects").value(5.0))
			// UE1.2 : < 10 : non validée.
			.andExpect(jsonPath("$[1].average").value(8.0))
			.andExpect(jsonPath("$[1].status").value("non_validee"))
			// UE1.3 : pas de moyenne publiée : en cours, average null.
			.andExpect(jsonPath("$[2].average").doesNotExist())
			.andExpect(jsonPath("$[2].status").value("en_cours"))
			// UE1.4 : >= 10 et complète : validée.
			.andExpect(jsonPath("$[3].average").value(14.1))
			.andExpect(jsonPath("$[3].status").value("validee"));
	}

	@Test
	void ueBecomesValidatedOnceNothingIsPending() throws Exception {
		// UE1.1 (12,15) passe de « en cours » à « validée » quand plus aucune de ses évaluations n'est en attente.
		jdbc.sql("update grade set status = 'NOTE', score = 10 where student_id = :s and status = 'ATT'")
			.param("s", a.studentId())
			.update();
		for (UUID evaluation : new UUID[] { evalToday, evalUndated, evalSoutenance }) {
			insertGrade(a, evaluation, "NOTE", "10", NOW);
		}

		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].status").value("validee"));
	}

	@Test
	void ueWithoutEctsGivesZero() throws Exception {
		jdbc.sql("update ue set ects = null where id = :id").param("id", ue3).update();

		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[2].ects").value(0));
	}

	@Test
	void listOfEnrolledSemesterWithoutUeIsEmpty() throws Exception {
		mockMvc.perform(listOf(semesterOnlyA).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void listNeverShowsAnotherStudentsAverages() throws Exception {
		// B suit le même semestre mais n'a ni notes ni moyennes : pas celles de A.
		mockMvc.perform(listOf(semesterShared).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(4)))
			.andExpect(jsonPath("$[*].average").value(everyItem(nullValue())))
			.andExpect(jsonPath("$[*].status").value(contains("en_cours", "en_cours", "en_cours", "en_cours")));
	}

	@Test
	void semesterNotFollowedGives404() throws Exception {
		for (UUID semester : new UUID[] { semesterOnlyB, semesterNobody, UUID.randomUUID() }) {
			mockMvc.perform(listOf(semester).with(asStudent(a)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
		mockMvc.perform(listOf(semesterShared).with(asStudent(c))).andExpect(status().isNotFound());
	}

	@Test
	void missingSemesterIdGives400() throws Exception {
		mockMvc.perform(get(PATH).with(asStudent(a))).andExpect(status().isBadRequest());
	}

	@Test
	void malformedIdentifiersGive400() throws Exception {
		mockMvc.perform(get(PATH).param("semesterId", "pas-un-uuid").with(asStudent(a)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get(PATH + "/pas-un-uuid").with(asStudent(a))).andExpect(status().isBadRequest());
	}

	// --- détail --------------------------------------------------------------------------------------------------

	@Test
	void detailListsModulesWithCoefficientInThisUe() throws Exception {
		// UE1.1 : R1.01 (6), R1.03 (6), SAÉ1.01 (6) dans l'ordre du programme ; total 18.
		mockMvc.perform(detailOf(ue1).with(asStudent(a)))
			.andExpect(status().isOk())
			// Les 11 champs de UeDetail.
			.andExpect(jsonPath("$", aMapWithSize(11)))
			.andExpect(jsonPath("$.id").value(ue1.toString()))
			.andExpect(jsonPath("$.semesterId").value(semesterShared.toString()))
			.andExpect(jsonPath("$.code").value("UE1.1"))
			.andExpect(jsonPath("$.average").value(12.15))
			.andExpect(jsonPath("$.status").value("en_cours"))
			.andExpect(jsonPath("$.modules[*].code").value(contains("R1.01", "R1.03", "SAÉ1.01")))
			.andExpect(jsonPath("$.modules[*].coefficient").value(contains(6.0, 6.0, 6.0)))
			.andExpect(jsonPath("$.totalCoefficient").value(18.0));

		// UE1.2 : R1.01 pèse 2 ici (6 dans l'UE1.1, 6 = coefficient principal dans /api/me/ressources), R1.03 pèse 1.
		mockMvc.perform(detailOf(ue2).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.modules[*].code").value(contains("R1.01", "R1.03", "R1.02")))
			.andExpect(jsonPath("$.modules[*].coefficient").value(contains(2.0, 1.0, 4.0)))
			.andExpect(jsonPath("$.totalCoefficient").value(7.0))
			.andExpect(jsonPath("$.status").value("non_validee"));
	}

	@Test
	void totalCoefficientIsTheSumOfModuleCoefficients() throws Exception {
		for (UUID ue : new UUID[] { ue1, ue2, ue3, ue4 }) {
			String body = mockMvc.perform(detailOf(ue).with(asStudent(a)))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
			double total = ((Number) JsonPath.read(body, "$.totalCoefficient")).doubleValue();
			List<Number> coefficients = JsonPath.read(body, "$.modules[*].coefficient");
			assertThat(total).isEqualTo(coefficients.stream().mapToDouble(Number::doubleValue).sum());
		}
	}

	@Test
	void detailModuleIsAModuleSummaryWithAverageInUe() throws Exception {
		mockMvc.perform(detailOf(ue1).with(asStudent(a)))
			.andExpect(status().isOk())
			// Les 7 champs de ModuleSummary + averageInUe.
			.andExpect(jsonPath("$.modules[1]", aMapWithSize(8)))
			.andExpect(jsonPath("$.modules[1].id").value(r103.toString()))
			.andExpect(jsonPath("$.modules[1].kind").value("RESSOURCE"))
			// Moyenne du module (toutes UE confondues) et moyenne officielle dans CETTE UE.
			.andExpect(jsonPath("$.modules[1].average").value(9.40))
			.andExpect(jsonPath("$.modules[1].averageInUe").value(10.20))
			// Toutes les UE du module restent dans ueContributions.
			.andExpect(jsonPath("$.modules[1].ueContributions", hasSize(2)))
			.andExpect(jsonPath("$.modules[1].ueContributions[*].code").value(contains("UE1.1", "UE1.2")))
			// Pas de MODULE_IN_UE publiée : null, jamais inventée.
			.andExpect(jsonPath("$.modules[0].averageInUe").doesNotExist())
			.andExpect(jsonPath("$.modules[0].average").value(12.0))
			.andExpect(jsonPath("$.modules[2].averageInUe").doesNotExist())
			.andExpect(jsonPath("$.modules[2].average").value(14.25));

		// La moyenne dans l'UE1.2 de R1.03 n'est pas publiée : l'UE1.1 n'a pas déteint.
		mockMvc.perform(detailOf(ue2).with(asStudent(a)))
			.andExpect(jsonPath("$.modules[1].code").value("R1.03"))
			.andExpect(jsonPath("$.modules[1].averageInUe").doesNotExist());
	}

	@Test
	void weightedFormulaExplainsTheOfficialAverage() throws Exception {
		// UE1.1 : (12 × 6 + 10,20 × 6 + 14,25 × 6) = 218,70 ; ÷ 18 = 12,15 : retrouve la moyenne officielle.
		mockMvc.perform(detailOf(ue1).with(asStudent(a)))
			.andExpect(jsonPath("$.weightedFormula").value("218,70 points ÷ 18 coefficients = 12,15/20"));
		// UE1.2 : les moyennes de modules ne retrouvent pas 8,00 : la moyenne officielle l'emporte.
		mockMvc.perform(detailOf(ue2).with(asStudent(a)))
			.andExpect(jsonPath("$.weightedFormula").value("Moyenne officielle ScoDoc"));
		// UE1.3 : rien de publié.
		mockMvc.perform(detailOf(ue3).with(asStudent(a)))
			.andExpect(jsonPath("$.weightedFormula").value("Aucune moyenne d'UE publiée"));
	}

	@Test
	void ueWithoutModuleHasEmptyDetail() throws Exception {
		mockMvc.perform(detailOf(ue3).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.modules", hasSize(0)))
			.andExpect(jsonPath("$.totalCoefficient").value(0))
			.andExpect(jsonPath("$.upcomingEvaluations", hasSize(0)))
			.andExpect(jsonPath("$.average").doesNotExist())
			.andExpect(jsonPath("$.status").value("en_cours"));
	}

	@Test
	void upcomingEvaluationsAreFutureAttOnly() throws Exception {
		// UE1.1 : aujourd'hui (2026-11-15) sans note, puis la synthèse ATT du 8/12, puis la soutenance sans ligne de
		// note du 15/12. Exclues : celle d'hier (ATT mais passée), « Sans date », « Déjà noté » (noté, même futur).
		mockMvc.perform(detailOf(ue1).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.upcomingEvaluations", hasSize(3)))
			.andExpect(jsonPath("$.upcomingEvaluations[*].date").value(contains("2026-11-15", "2026-12-08", "2026-12-15")))
			.andExpect(jsonPath("$.upcomingEvaluations[*].label").value(contains("R1.01 · Contrôle du jour",
					"R1.03 · Synthèse du semestre", "SAÉ1.01 · Soutenance finale")))
			// Les 10 champs de UpcomingEvaluation.
			.andExpect(jsonPath("$.upcomingEvaluations[0]", aMapWithSize(10)))
			.andExpect(jsonPath("$.upcomingEvaluations[0].id").value(evalToday.toString()))
			.andExpect(jsonPath("$.upcomingEvaluations[0].moduleId").value(r101.toString()))
			.andExpect(jsonPath("$.upcomingEvaluations[0].moduleCode").value("R1.01"))
			.andExpect(jsonPath("$.upcomingEvaluations[0].moduleTitle").value("Initiation au développement"))
			.andExpect(jsonPath("$.upcomingEvaluations[0].moduleKind").value("RESSOURCE"))
			// 1 / (1 + 1 + 1 + 1), coefficient de R1.01 dans l'UE1.1, moyenne actuelle de R1.01.
			.andExpect(jsonPath("$.upcomingEvaluations[0].weightInModule").value(0.25))
			.andExpect(jsonPath("$.upcomingEvaluations[0].ueCoefficient").value(6.0))
			.andExpect(jsonPath("$.upcomingEvaluations[0].currentModuleAverage").value(12.0))
			// Synthèse : 3 sur 3 + 1 + 1 + 2 + 1 + 1 = 9, moyenne 9,40.
			.andExpect(jsonPath("$.upcomingEvaluations[1].weightInModule").value(0.3333))
			.andExpect(jsonPath("$.upcomingEvaluations[1].currentModuleAverage").value(9.40))
			// Soutenance : 1 sur 2, SAÉ1.01.
			.andExpect(jsonPath("$.upcomingEvaluations[2].id").value(evalSoutenance.toString()))
			.andExpect(jsonPath("$.upcomingEvaluations[2].moduleKind").value("SAE"))
			.andExpect(jsonPath("$.upcomingEvaluations[2].weightInModule").value(0.5))
			.andExpect(jsonPath("$.upcomingEvaluations[2].ueCoefficient").value(6.0))
			.andExpect(jsonPath("$.upcomingEvaluations[2].currentModuleAverage").value(14.25));
	}

	@Test
	void upcomingEvaluationUsesTheCoefficientOfTheUeBeingViewed() throws Exception {
		// UE1.2 : R1.01 n'y pèse que 2 (6 dans l'UE1.1) ; l'ABJ future de R1.02 n'est pas « à venir ».
		mockMvc.perform(detailOf(ue2).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.upcomingEvaluations[*].label").value(contains("R1.01 · Contrôle du jour",
					"R1.03 · Synthèse du semestre")))
			.andExpect(jsonPath("$.upcomingEvaluations[0].ueCoefficient").value(2.0))
			.andExpect(jsonPath("$.upcomingEvaluations[1].ueCoefficient").value(1.0));
	}

	@Test
	void evaluationOfTodayIsUpcomingButNotYesterdays() throws Exception {
		// L'horloge de test est figée au 2026-11-15 : « aujourd'hui » compte, la veille non.
		assertThat(TODAY).isEqualTo(LocalDate.of(2026, 11, 15));
		mockMvc.perform(detailOf(ue1).with(asStudent(a)))
			.andExpect(jsonPath("$.upcomingEvaluations[?(@.date == '2026-11-15')]", hasSize(1)))
			.andExpect(jsonPath("$.upcomingEvaluations[?(@.date == '2026-11-14')]", hasSize(0)));
	}

	@Test
	void moduleWithZeroCoefficientDoesNotWeighOnTheUe() throws Exception {
		// Un module de coefficient 0 dans l'UE1.4 : listé, mais ni « à venir » ni facteur de complétude.
		UUID r106 = insertModule(semesterShared, "R1.06", "Sans poids", "RESSOURCE", 6);
		setModuleCoefficient(r106, ue4, "0");
		insertEvaluation(r106, "Futur sans poids", "TP", LocalDate.of(2026, 12, 20), "1");

		mockMvc.perform(detailOf(ue4).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.modules[*].code").value(contains("R1.05", "R1.06")))
			.andExpect(jsonPath("$.totalCoefficient").value(4.0))
			.andExpect(jsonPath("$.upcomingEvaluations", hasSize(0)))
			.andExpect(jsonPath("$.status").value("validee"));
	}

	@Test
	void detailNeverShowsAnotherStudentsGrades() throws Exception {
		// B : mêmes modules, aucune note ni moyenne : les évaluations datées d'aujourd'hui ou plus tard sont toutes à venir.
		mockMvc.perform(detailOf(ue1).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.average").doesNotExist())
			.andExpect(jsonPath("$.modules[*].average").value(everyItem(nullValue())))
			.andExpect(jsonPath("$.modules[*].averageInUe").value(everyItem(nullValue())))
			.andExpect(jsonPath("$.weightedFormula").value("Aucune moyenne d'UE publiée"))
			// Aujourd'hui, « Déjà noté » (sans note pour B), la synthèse et la soutenance.
			.andExpect(jsonPath("$.upcomingEvaluations", hasSize(4)))
			.andExpect(jsonPath("$.upcomingEvaluations[*].currentModuleAverage").value(everyItem(nullValue())));
	}

	@Test
	void ueOfOtherSemesterGives404() throws Exception {
		UUID ueOfB = insertUe(semesterOnlyB, "UE3.1", "Réservée à B", 1);
		UUID ueNobody = insertUe(semesterNobody, "UE5.1", "Sans inscrit", 1);
		for (UUID id : new UUID[] { ueOfB, ueNobody, UUID.randomUUID() }) {
			mockMvc.perform(detailOf(id).with(asStudent(a)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
		// B suit la sienne et pas celle de A ; A suit la sienne.
		mockMvc.perform(detailOf(ueOfB).with(asStudent(b))).andExpect(status().isOk());
		mockMvc.perform(detailOf(ue1).with(asStudent(b))).andExpect(status().isOk());
		mockMvc.perform(detailOf(ue1).with(asStudent(a))).andExpect(status().isOk());
		// C n'est inscrit à rien.
		mockMvc.perform(detailOf(ue1).with(asStudent(c))).andExpect(status().isNotFound());
	}

	// --- requêtes ------------------------------------------------------------------------------------------------

	@Test
	void listDoesNotGrowWithTheNumberOfUesOrModules() throws Exception {
		Statistics statistics = statistics();
		long before = countStatements(statistics, listOf(semesterShared));
		addModulesWithEvaluations(10);

		long after = countStatements(statistics, listOf(semesterShared));

		assertThat(after).isEqualTo(before);
		// compte + semestre + UE + coefficients + évaluations et notes + moyennes d'UE.
		assertThat(after).isLessThanOrEqualTo(6);
	}

	@Test
	void detailDoesNotGrowWithTheNumberOfModulesOrEvaluations() throws Exception {
		Statistics statistics = statistics();
		long empty = countStatements(statistics, detailOf(ue3));
		long before = countStatements(statistics, detailOf(ue1));
		addModulesWithEvaluations(10);

		long after = countStatements(statistics, detailOf(ue1));

		// Le nombre de requêtes ne dépend ni du nombre de modules ni d'évaluations : pas de N+1.
		assertThat(after).isEqualTo(before);
		// compte + UE + modules de l'UE + contributions du semestre + évaluations et notes + moyennes de modules
		// + moyenne d'UE + moyennes de modules dans l'UE ; moins pour une UE sans module.
		assertThat(after).isLessThanOrEqualTo(8);
		assertThat(empty).isLessThanOrEqualTo(after);
	}

	// --- sécurité ------------------------------------------------------------------------------------------------

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(listOf(semesterShared)).andExpect(status().isUnauthorized());
		mockMvc.perform(detailOf(ue1)).andExpect(status().isUnauthorized());
	}

	@Test
	void accountWithoutStudentGets403() throws Exception {
		mockMvc.perform(listOf(semesterShared).with(asStudent(unlinked)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		mockMvc.perform(detailOf(ue1).with(asStudent(unlinked))).andExpect(status().isForbidden());
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	private void addModulesWithEvaluations(int count) {
		for (int i = 0; i < count; i++) {
			UUID module = insertModule(semesterShared, "R9." + i, "Extra " + i, "RESSOURCE", 10 + i);
			setModuleCoefficient(module, ue1, "1");
			setModuleCoefficient(module, ue2, "1");
			insertGrade(a, insertEvaluation(module, "Noté", "TP", LocalDate.of(2026, 10, 1), "1"), "NOTE", "12",
					NOW.minus(Duration.ofDays(40)));
			insertEvaluation(module, "À venir", "TP", LocalDate.of(2026, 12, 1), "1");
		}
	}

	private static MockHttpServletRequestBuilder listOf(UUID semester) {
		return get(PATH).param("semesterId", semester.toString());
	}

	private static MockHttpServletRequestBuilder detailOf(UUID ue) {
		return get(PATH + "/" + ue);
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
