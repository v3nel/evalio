package fr.evalio.backend.features.grades;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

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
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/ressources} et {@code /api/me/ressources/{id}} de bout en bout (vraie base, vraie sécurité, horloge
 * figée au 2026-11-15 par {@link AbstractMeIT}).
 *
 * <p>
 * Seuil de confidentialité : pas de {@code @TestPropertySource(min-group-size=3)} (qui créerait un second contexte
 * Spring). Les statistiques de promo sont celles que ScoDoc publie avec la moyenne de l'étudiant
 * ({@code official_average.promo_count}) : on teste donc le seuil par défaut de 5 en écrivant directement 4 puis 5
 * dans cette colonne, sans fabriquer cinq étudiants.
 *
 * <p>
 * Jeu de données (semestre {@link #semesterShared}, étudiants A et B inscrits ; seul A a des notes) : deux UE ;
 * {@code R1.01} (coef 6 en UE1.1, 2 en UE1.2) ; {@code R1.03} avec l'exemple de {@code docs/calcul-moyennes.md}
 * (9,40) ; {@code SAÉ1.01} (une note, une évaluation sans ligne de note) ; {@code R1.02} (une dispense) ;
 * {@code R1.04} sans UE ni évaluation.
 */
class MeModulesIT extends AbstractMeIT {

	private static final String PATH = "/api/me/ressources";

	private static final String R103_FORMULA = "(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20";

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private UUID ue1;

	private UUID ue2;

	private UUID r101;

	private UUID r102;

	private UUID r103;

	private UUID r104;

	private UUID sae101;

	private UUID evalRepresentation;

	private UUID evalAssembleur;

	private UUID evalSynthese;

	@BeforeEach
	void seedModules() {
		ue1 = insertUe(semesterShared, "UE1.1", "Réaliser", 1);
		ue2 = insertUe(semesterShared, "UE1.2", "Optimiser", 2);

		r101 = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		setModuleCoefficient(r101, ue1, "6");
		setModuleCoefficient(r101, ue2, "2");

		r103 = insertModule(semesterShared, "R1.03", "Architecture des ordinateurs", "RESSOURCE", 2);
		setModuleCoefficient(r103, ue2, "1");
		setModuleCoefficient(r103, ue1, "6");
		// Exemple de docs/calcul-moyennes.md : (18 + 11 + 9 × 2 + 0) ÷ 5 = 9,40, 4 comptées sur 6.
		evalRepresentation = insertEvaluation(r103, "Représentation des données", "TP", LocalDate.of(2026, 11, 12),
				"1");
		UUID evalArchitecture = insertEvaluation(r103, "Architecture et processeur", "DS", LocalDate.of(2026, 11, 5),
				"1");
		UUID evalLogique = insertEvaluation(r103, "Logique combinatoire", "TP", LocalDate.of(2026, 10, 29), "2");
		evalAssembleur = insertEvaluation(r103, "Assembleur : prise en main", "TP", LocalDate.of(2026, 10, 22), "1");
		UUID evalMemoire = insertEvaluation(r103, "Organisation de la mémoire", "TP", LocalDate.of(2026, 10, 15),
				"1");
		evalSynthese = insertEvaluation(r103, "Synthèse du semestre", "DS", LocalDate.of(2026, 12, 8), "3");
		insertGrade(a, evalRepresentation, "NOTE", "18", NOW.minus(Duration.ofDays(1)));
		insertGrade(a, evalArchitecture, "NOTE", "11", NOW.minus(Duration.ofDays(30)));
		insertGrade(a, evalLogique, "NOTE", "9", NOW.minus(Duration.ofDays(30)));
		insertGrade(a, evalAssembleur, "ABS", null, NOW.minus(Duration.ofDays(30)));
		insertGrade(a, evalMemoire, "ABJ", null, NOW.minus(Duration.ofDays(1)));
		insertGrade(a, evalSynthese, "ATT", null, NOW.minus(Duration.ofHours(1)));

		sae101 = insertModule(semesterShared, "SAÉ1.01", "Implémentation d'un besoin client", "SAE", 3);
		setModuleCoefficient(sae101, ue1, "6");
		UUID livrable = insertEvaluation(sae101, "Livrable", "Projet", LocalDate.of(2026, 11, 8), "1");
		insertEvaluation(sae101, "Soutenance finale", "Soutenance", LocalDate.of(2026, 12, 15), "1");
		insertGrade(a, livrable, "NOTE", "14.25", NOW.minus(Duration.ofDays(20)));

		r102 = insertModule(semesterShared, "R1.02", "Développement d'interfaces web", "RESSOURCE", 4);
		setModuleCoefficient(r102, ue2, "4");
		insertGrade(a, insertEvaluation(r102, "Oral dispensé", "TP", LocalDate.of(2026, 11, 2), "1"), "DISP", null,
				NOW.minus(Duration.ofDays(20)));

		r104 = insertModule(semesterShared, "R1.04", "Sans UE", "RESSOURCE", 5);
	}

	// --- liste ---------------------------------------------------------------------------------------------------

	@Test
	void listReturnsRessourcesAndSaes() throws Exception {
		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(5)))
			// Dans l'ordre du programme (position), ressources et SAÉ mêlées.
			.andExpect(jsonPath("$[*].code").value(contains("R1.01", "R1.03", "SAÉ1.01", "R1.02", "R1.04")))
			.andExpect(jsonPath("$[*].kind").value(contains("RESSOURCE", "RESSOURCE", "SAE", "RESSOURCE",
					"RESSOURCE")))
			.andExpect(jsonPath("$[0]", aMapWithSize(7)))
			.andExpect(jsonPath("$[0].id").value(r101.toString()))
			.andExpect(jsonPath("$[0].title").value("Initiation au développement"))
			// Aucune note : pas de moyenne.
			.andExpect(jsonPath("$[0].average").doesNotExist())
			.andExpect(jsonPath("$[1].average").value(9.40))
			.andExpect(jsonPath("$[2].average").value(14.25));
	}

	@Test
	void moduleCoefficientIsTheLargestUeCoefficient() throws Exception {
		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			// R1.01 pèse 6 en UE1.1 et 2 en UE1.2 : 6 (le coefficient principal), pas 8 (la somme).
			.andExpect(jsonPath("$[0].coefficient").value(6.0))
			.andExpect(jsonPath("$[0].ueContributions", hasSize(2)))
			// Contributions dans l'ordre des UE, avec le coefficient dans chaque UE.
			.andExpect(jsonPath("$[0].ueContributions[*].code").value(contains("UE1.1", "UE1.2")))
			.andExpect(jsonPath("$[0].ueContributions[0]", aMapWithSize(4)))
			.andExpect(jsonPath("$[0].ueContributions[0].ueId").value(ue1.toString()))
			.andExpect(jsonPath("$[0].ueContributions[0].title").value("Réaliser"))
			.andExpect(jsonPath("$[0].ueContributions[0].coefficient").value(6.0))
			.andExpect(jsonPath("$[0].ueContributions[1].coefficient").value(2.0))
			// R1.03 : insérées dans l'ordre inverse, triées par UE.
			.andExpect(jsonPath("$[1].ueContributions[*].code").value(contains("UE1.1", "UE1.2")))
			// Un module sans UE : coefficient 0, aucune contribution.
			.andExpect(jsonPath("$[4].coefficient").value(0.0))
			.andExpect(jsonPath("$[4].ueContributions", hasSize(0)));
	}

	@Test
	void listPrefersTheOfficialAverage() throws Exception {
		insertModuleAverage(a, semesterShared, r103, "14.20", null, null);

		mockMvc.perform(listOf(semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[1].average").value(14.20));
	}

	@Test
	void listIsScopedToTheStudentsOwnGrades() throws Exception {
		// B est inscrit au même semestre mais n'a aucune note : jamais celles de A.
		mockMvc.perform(listOf(semesterShared).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(5)))
			.andExpect(jsonPath("$[*].average").value(everyItem(nullValue())));
	}

	@Test
	void listOfASemesterWithoutModulesIsEmpty() throws Exception {
		mockMvc.perform(listOf(semesterOnlyA).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void listOfASemesterNotFollowedGives404() throws Exception {
		insertModule(semesterOnlyB, "R3.01", "Réservé à B", "RESSOURCE", 1);

		// S3 : seul B y est inscrit ; S5 : personne ; inconnu : n'existe pas. Trois 404 indiscernables.
		for (UUID semester : new UUID[] { semesterOnlyB, semesterNobody, UUID.randomUUID() }) {
			mockMvc.perform(listOf(semester).with(asStudent(a)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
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
	void detailOfSharedModule() throws Exception {
		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			// Les 15 champs de ModuleDetail.
			.andExpect(jsonPath("$", aMapWithSize(15)))
			.andExpect(jsonPath("$.id").value(r103.toString()))
			.andExpect(jsonPath("$.semesterId").value(semesterShared.toString()))
			.andExpect(jsonPath("$.code").value("R1.03"))
			.andExpect(jsonPath("$.kind").value("RESSOURCE"))
			.andExpect(jsonPath("$.coefficient").value(6.0))
			.andExpect(jsonPath("$.average").value(9.40))
			.andExpect(jsonPath("$.ueContributions", hasSize(2)))
			.andExpect(jsonPath("$.countedEvaluations").value(4))
			.andExpect(jsonPath("$.totalEvaluations").value(6))
			.andExpect(jsonPath("$.absencesAsZero").value(1))
			.andExpect(jsonPath("$.weightedFormula").value(R103_FORMULA))
			// Pas de moyenne de promo publiée par ScoDoc pour cet étudiant.
			.andExpect(jsonPath("$.promotionAverage").doesNotExist())
			.andExpect(jsonPath("$.promotionCount").value(0))
			// De la plus récente à la plus ancienne ; les 9 champs de Evaluation.
			.andExpect(jsonPath("$.evaluations[*].title").value(contains("Synthèse du semestre",
					"Représentation des données", "Architecture et processeur", "Logique combinatoire",
					"Assembleur : prise en main", "Organisation de la mémoire")))
			.andExpect(jsonPath("$.evaluations[1]", aMapWithSize(9)))
			.andExpect(jsonPath("$.evaluations[1].id").value(evalRepresentation.toString()))
			.andExpect(jsonPath("$.evaluations[1].type").value("TP"))
			.andExpect(jsonPath("$.evaluations[1].date").value("2026-11-12"))
			.andExpect(jsonPath("$.evaluations[1].coefficient").value(1.0))
			.andExpect(jsonPath("$.evaluations[1].grade", aMapWithSize(3)))
			.andExpect(jsonPath("$.evaluations[1].grade.status").value("NOTE"))
			.andExpect(jsonPath("$.evaluations[1].grade.score").value(18.0))
			.andExpect(jsonPath("$.evaluations[1].grade.maxScore").value(20.0))
			// 1 sur 9 (somme des coefficients : 1 + 1 + 2 + 1 + 1 + 3), y compris la synthèse en attente ; 4 décimales.
			.andExpect(jsonPath("$.evaluations[1].weightInModule").value(0.1111))
			.andExpect(jsonPath("$.evaluations[3].weightInModule").value(0.2222));
	}

	@Test
	void detailGradeStatuses() throws Exception {
		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[*].grade.status")
				.value(contains("ATT", "NOTE", "NOTE", "NOTE", "ABS", "ABJ")))
			// ABS : le score stocké (ici aucun) ; il compte 0 dans la moyenne (absencesAsZero).
			.andExpect(jsonPath("$.evaluations[4].grade.score").doesNotExist())
			.andExpect(jsonPath("$.evaluations[5].grade.score").doesNotExist())
			.andExpect(jsonPath("$.evaluations[0].publishedAt").doesNotExist())
			.andExpect(jsonPath("$.evaluations[5].publishedAt").doesNotExist());
		mockMvc.perform(detailOf(r102).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[0].grade.status").value("DISP"))
			.andExpect(jsonPath("$.countedEvaluations").value(0))
			.andExpect(jsonPath("$.totalEvaluations").value(1))
			.andExpect(jsonPath("$.average").doesNotExist())
			.andExpect(jsonPath("$.weightedFormula").value("Aucune note comptée"));
	}

	@Test
	void evaluationWithoutGradeRowIsPending() throws Exception {
		// « Soutenance finale » n'a aucune ligne grade : ATT, barème 20, comptée dans le total, sans publishedAt.
		mockMvc.perform(detailOf(sae101).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("SAE"))
			.andExpect(jsonPath("$.evaluations[0].title").value("Soutenance finale"))
			.andExpect(jsonPath("$.evaluations[0].type").value("Soutenance"))
			.andExpect(jsonPath("$.evaluations[0].grade.status").value("ATT"))
			.andExpect(jsonPath("$.evaluations[0].grade.score").doesNotExist())
			.andExpect(jsonPath("$.evaluations[0].grade.maxScore").value(20.0))
			.andExpect(jsonPath("$.evaluations[0].isNew").value(false))
			.andExpect(jsonPath("$.evaluations[0].publishedAt").doesNotExist())
			.andExpect(jsonPath("$.evaluations[0].weightInModule").value(0.5))
			.andExpect(jsonPath("$.evaluations[1].weightInModule").value(0.5))
			.andExpect(jsonPath("$.countedEvaluations").value(1))
			.andExpect(jsonPath("$.totalEvaluations").value(2))
			.andExpect(jsonPath("$.average").value(14.25))
			.andExpect(jsonPath("$.weightedFormula").value("14,25 × 1 ÷ 1 = 14,25/20"));
	}

	@Test
	void detailOfAnotherStudentShowsOnlyHisOwnGrades() throws Exception {
		// B n'a aucune note : tout est en attente, rien de A ne fuit.
		mockMvc.perform(detailOf(r103).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.average").doesNotExist())
			.andExpect(jsonPath("$.countedEvaluations").value(0))
			.andExpect(jsonPath("$.totalEvaluations").value(6))
			.andExpect(jsonPath("$.evaluations[*].grade.status")
				.value(everyItem(is("ATT"))))
			.andExpect(jsonPath("$.weightedFormula").value("Aucune note comptée"));
	}

	@Test
	void officialAverageWinsAndFormulaSaysSo() throws Exception {
		insertModuleAverage(a, semesterShared, r103, "14.20", null, null);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.average").value(14.20))
			// Le calcul local (9,40) diffère de l'officielle : la formule renvoie à ScoDoc.
			.andExpect(jsonPath("$.weightedFormula").value("Moyenne officielle ScoDoc"))
			// Les compteurs restent ceux du calcul local.
			.andExpect(jsonPath("$.countedEvaluations").value(4));
	}

	@Test
	void officialAverageEqualToTheLocalOneKeepsTheFormula() throws Exception {
		insertModuleAverage(a, semesterShared, r103, "9.40", null, null);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.average").value(9.40))
			.andExpect(jsonPath("$.weightedFormula").value(R103_FORMULA));
	}

	@Test
	void moduleWithoutEvaluationAndWithoutUe() throws Exception {
		mockMvc.perform(detailOf(r104).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.coefficient").value(0.0))
			.andExpect(jsonPath("$.ueContributions", hasSize(0)))
			.andExpect(jsonPath("$.evaluations", hasSize(0)))
			.andExpect(jsonPath("$.countedEvaluations").value(0))
			.andExpect(jsonPath("$.totalEvaluations").value(0))
			.andExpect(jsonPath("$.absencesAsZero").value(0))
			.andExpect(jsonPath("$.average").doesNotExist());
	}

	@Test
	void evaluationWithoutDateComesLastWithNullDate() throws Exception {
		insertEvaluation(r104, "Sans date", "AUTRE", null, "2");
		insertEvaluation(r104, "Datée", "TP", LocalDate.of(2026, 9, 30), "2");

		mockMvc.perform(detailOf(r104).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[*].title").value(contains("Datée", "Sans date")))
			.andExpect(jsonPath("$.evaluations[1].date").doesNotExist())
			.andExpect(jsonPath("$.evaluations[1].type").value("AUTRE"))
			.andExpect(jsonPath("$.evaluations[0].weightInModule").value(0.5));
	}

	@Test
	void weightInModuleIsNullWhenAllCoefficientsAreZero() throws Exception {
		insertEvaluation(r104, "Bonus", "TP", LocalDate.of(2026, 9, 30), "0");

		mockMvc.perform(detailOf(r104).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[0].weightInModule").doesNotExist());
	}

	// --- 404 -----------------------------------------------------------------------------------------------------

	@Test
	void moduleOfOtherSemesterGives404() throws Exception {
		UUID moduleOfB = insertModule(semesterOnlyB, "R3.01", "Réservé à B", "RESSOURCE", 1);
		UUID moduleNobody = insertModule(semesterNobody, "R5.01", "Personne", "RESSOURCE", 1);
		UUID moduleOfA = insertModule(semesterOnlyA, "R2.01", "Réservé à A", "RESSOURCE", 1);

		// A ne suit ni S3 ni S5 : 404. Un module inexistant donne exactement la même réponse.
		for (UUID id : new UUID[] { moduleOfB, moduleNobody, UUID.randomUUID() }) {
			mockMvc.perform(detailOf(id).with(asStudent(a)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
		// B suit bien le sien, A le sien ; et B n'a pas accès à celui de A.
		mockMvc.perform(detailOf(moduleOfB).with(asStudent(b))).andExpect(status().isOk());
		mockMvc.perform(detailOf(moduleOfA).with(asStudent(a))).andExpect(status().isOk());
		mockMvc.perform(detailOf(moduleOfA).with(asStudent(b))).andExpect(status().isNotFound());
	}

	@Test
	void moduleOfAWithdrawnStudentStaysReadable() throws Exception {
		// Inscription D (démission) : toujours une inscription, comme pour /api/me/semesters.
		enroll(c, semesterShared, "G9", "D");

		mockMvc.perform(detailOf(r103).with(asStudent(c))).andExpect(status().isOk());
	}

	@Test
	void studentWithoutEnrollmentGets404() throws Exception {
		mockMvc.perform(detailOf(r103).with(asStudent(c))).andExpect(status().isNotFound());
	}

	// --- moyenne de la promo -------------------------------------------------------------------------------------

	@Test
	void promoAverageHiddenBelowThreshold() throws Exception {
		// Seuil par défaut : evalio.privacy.min-group-size = 5.
		insertModuleAverage(a, semesterShared, r103, "9.40", "11.80", 4);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.promotionAverage").doesNotExist())
			// Pas d'effectif non plus : 4 est lui-même l'information qu'on protège.
			.andExpect(jsonPath("$.promotionCount").value(0));
	}

	@Test
	void promoAverageShownAtThreshold() throws Exception {
		insertModuleAverage(a, semesterShared, r103, "9.40", "11.80", 5);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.promotionAverage").value(11.80))
			.andExpect(jsonPath("$.promotionCount").value(5));
	}

	@Test
	void promoAverageHiddenWhenScoDocDoesNotPublishIt() throws Exception {
		// show_moypromo désactivé : ni moyenne ni effectif (V5), même si l'étudiant a une moyenne officielle.
		insertModuleAverage(a, semesterShared, r103, "9.40", null, null);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.promotionAverage").doesNotExist())
			.andExpect(jsonPath("$.promotionCount").value(0));
	}

	@Test
	void promoAverageHiddenWhenOnlyTheCountIsKnown() throws Exception {
		insertModuleAverage(a, semesterShared, r103, "9.40", null, 108);

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.promotionAverage").doesNotExist())
			.andExpect(jsonPath("$.promotionCount").value(0));
	}

	// --- nouvelle note -------------------------------------------------------------------------------------------

	@Test
	void isNewComparesFirstSeenAtWithThePreviousLogin() throws Exception {
		// Connexion précédente il y a 10 jours : la note vue il y a 1 jour est nouvelle, celles de il y a 30 non.
		setPreviousLogin(a, NOW.minus(Duration.ofDays(10)));

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[?(@.id == '" + evalRepresentation + "')].isNew").value(contains(true)))
			.andExpect(jsonPath("$.evaluations[?(@.isNew == true)]", hasSize(1)))
			.andExpect(jsonPath("$.evaluations[?(@.id == '" + evalRepresentation + "')].publishedAt")
				.value(contains(NOW.minus(Duration.ofDays(1)).toString())));

		// Connexion précédente il y a 12 heures : plus rien de nouveau.
		setPreviousLogin(a, NOW.minus(Duration.ofHours(12)));

		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[?(@.isNew == true)]", hasSize(0)));
	}

	@Test
	void firstLoginUsesTheSevenDayWindow() throws Exception {
		// Aucune connexion précédente (jeu de données de base) : 7 jours avant l'horloge figée.
		setPreviousLogin(a, null);
		insertGrade(a, insertEvaluation(r104, "Il y a 6 jours", "TP", LocalDate.of(2026, 11, 9), "1"), "NOTE", "12",
				NOW.minus(Duration.ofDays(6)));
		insertGrade(a, insertEvaluation(r104, "Il y a 8 jours", "TP", LocalDate.of(2026, 11, 7), "1"), "NOTE", "12",
				NOW.minus(Duration.ofDays(8)));

		mockMvc.perform(detailOf(r104).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.evaluations[?(@.title == 'Il y a 6 jours')].isNew").value(contains(true)))
			.andExpect(jsonPath("$.evaluations[?(@.title == 'Il y a 8 jours')].isNew").value(contains(false)));
		// Et dans R1.03 : seule la note vue il y a 1 jour est nouvelle.
		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(jsonPath("$.evaluations[?(@.isNew == true)].title").value(contains("Représentation des données")));
	}

	@Test
	void onlyPublishedNotesCanBeNew() throws Exception {
		setPreviousLogin(a, NOW.minus(Duration.ofDays(10)));
		// Vue il y a une heure mais ATT (synthèse) ou ABJ (mémoire, vue il y a 1 jour) : jamais « nouvelle ».
		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(jsonPath("$.evaluations[?(@.id == '" + evalSynthese + "')].isNew").value(contains(false)))
			.andExpect(jsonPath("$.evaluations[?(@.grade.status == 'ABJ')].isNew").value(contains(false)));
		// Une absence injustifiée est une note publiée : nouvelle, avec publishedAt.
		jdbc.sql("update grade set first_seen_at = :seen, updated_at = :seen where evaluation_id = :e")
			.param("seen", Timestamp.from(NOW.minus(Duration.ofHours(1))))
			.param("e", evalAssembleur)
			.update();
		mockMvc.perform(detailOf(r103).with(asStudent(a)))
			.andExpect(jsonPath("$.evaluations[?(@.id == '" + evalAssembleur + "')].isNew").value(contains(true)))
			.andExpect(jsonPath("$.evaluations[?(@.id == '" + evalAssembleur + "')].publishedAt")
				.value(contains(NOW.minus(Duration.ofHours(1)).toString())));
	}

	// --- requêtes SQL --------------------------------------------------------------------------------------------

	@Test
	void detailUsesAtMostTwoQueriesForEvaluationsAndGrades() throws Exception {
		Statistics statistics = statistics();

		// R1.04 : 0 évaluation, R1.03 : 6 évaluations avec notes, puis 30 évaluations de plus avec notes.
		long empty = countStatements(statistics, detailOf(r104));
		long six = countStatements(statistics, detailOf(r103));
		for (int i = 0; i < 30; i++) {
			insertGrade(a, insertEvaluation(r103, "Évaluation " + i, "TP", LocalDate.of(2026, 9, 1).plusDays(i), "1"),
					"NOTE", "10", NOW.minus(Duration.ofDays(40)));
		}
		long thirtySix = countStatements(statistics, detailOf(r103));

		// Le nombre de requêtes ne dépend pas du nombre d'évaluations : pas de N+1.
		assertThat(six).isEqualTo(empty);
		assertThat(thirtySix).isEqualTo(six);
		// compte (AccountStillValidFilter) + module + évaluations ET notes (une seule requête) + contributions aux UE
		// + moyenne officielle + connexion précédente.
		assertThat(thirtySix).isLessThanOrEqualTo(6);
	}

	@Test
	void listDoesNotGrowWithTheNumberOfModules() throws Exception {
		Statistics statistics = statistics();
		long before = countStatements(statistics, listOf(semesterShared));
		for (int i = 0; i < 10; i++) {
			UUID module = insertModule(semesterShared, "R9." + i, "Extra " + i, "RESSOURCE", 10 + i);
			setModuleCoefficient(module, ue1, "1");
			insertGrade(a, insertEvaluation(module, "Éval", "TP", LocalDate.of(2026, 10, 1), "1"), "NOTE", "12",
					NOW.minus(Duration.ofDays(40)));
		}

		long after = countStatements(statistics, listOf(semesterShared));

		assertThat(after).isEqualTo(before);
		// compte + semestre + modules + contributions + notes + moyennes officielles.
		assertThat(after).isLessThanOrEqualTo(6);
	}

	// --- sécurité ------------------------------------------------------------------------------------------------

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(listOf(semesterShared)).andExpect(status().isUnauthorized());
		mockMvc.perform(detailOf(r103)).andExpect(status().isUnauthorized());
	}

	@Test
	void accountWithoutStudentGets403() throws Exception {
		mockMvc.perform(listOf(semesterShared).with(asStudent(unlinked)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		mockMvc.perform(detailOf(r103).with(asStudent(unlinked))).andExpect(status().isForbidden());
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	private static MockHttpServletRequestBuilder listOf(UUID semester) {
		return get(PATH).param("semesterId", semester.toString());
	}

	private static MockHttpServletRequestBuilder detailOf(UUID module) {
		return get(PATH + "/" + module);
	}

	private Statistics statistics() {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		return statistics;
	}

	private long countStatements(Statistics statistics,
			MockHttpServletRequestBuilder request) throws Exception {
		statistics.clear();
		mockMvc.perform(request.with(asStudent(a))).andExpect(status().isOk());
		return statistics.getPrepareStatementCount();
	}

}
