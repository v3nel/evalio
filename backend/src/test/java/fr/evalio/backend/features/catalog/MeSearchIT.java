package fr.evalio.backend.features.catalog;

import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.support.AbstractMeIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/search} de bout en bout (vraie base avec l'extension {@code unaccent} de {@code V6}, vraie
 * sécurité, horloge figée par {@link AbstractMeIT}).
 *
 * <p>
 * Catalogue du semestre {@link #semesterShared} (A et B inscrits) : UE1.1 et UE1.2 ; R1.01, R1.02, R1.05 (ressources) ;
 * SAÉ1.01 ; trois modules aux caractères spéciaux ({@code X_1}, {@code R3.01} et {@code R3.02}). Le semestre
 * {@link #semesterOnlyB} (B seul) contient une UE « Secret de B » qu'A ne doit jamais voir.
 */
class MeSearchIT extends AbstractMeIT {

	private static final String PATH = "/api/me/search";

	private UUID ue11;

	private UUID r101;

	private UUID sae101;

	@BeforeEach
	void seedCatalogue() {
		ue11 = insertUe(semesterShared, "UE1.1", "Réaliser un développement d'application", 1);
		insertUe(semesterShared, "UE1.2", "Optimiser des applications informatiques", 2);
		r101 = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		insertModule(semesterShared, "R1.02", "Introduction aux Systèmes d'exploitation", "RESSOURCE", 2);
		insertModule(semesterShared, "R1.05", "Algorithmique", "RESSOURCE", 3);
		sae101 = insertModule(semesterShared, "SAÉ1.01", "Implémentation d'un besoin client", "SAE", 4);
		// Caractères spéciaux de LIKE ( % _ \ ) dans les titres et les codes.
		insertModule(semesterShared, "X_1", "Sous_titre", "RESSOURCE", 5);
		insertModule(semesterShared, "R3.01", "Réussite à 100% garantie", "RESSOURCE", 6);
		insertModule(semesterShared, "R3.02", "Chemin C:\\temp", "RESSOURCE", 7);
		insertUe(semesterOnlyB, "UE3.1", "Secret de B", 1);
	}

	// --- les six tests de l'issue --------------------------------------------------------------------------------

	@Test
	void findsByCodeCaseInsensitive() throws Exception {
		mockMvc.perform(search("r1.01", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(r101.toString()))
			.andExpect(jsonPath("$[0].kind").value("ressource"))
			.andExpect(jsonPath("$[0].code").value("R1.01"))
			.andExpect(jsonPath("$[0].title").value("Initiation au développement"));
		mockMvc.perform(search("UE1.1", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$[0].id").value(ue11.toString()))
			.andExpect(jsonPath("$[0].kind").value("ue"));
	}

	@Test
	void findsByTitleIgnoringAccents() throws Exception {
		// Sans accent dans la requête, accent dans le titre.
		mockMvc.perform(search("systemes", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("R1.02"));
		mockMvc.perform(search("algo", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$[0].title").value("Algorithmique"));
		// Accent et majuscule dans la requête, pas dans le titre : « Réaliser » ← « REALISER », « réalis ».
		mockMvc.perform(search("RÉALISER", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("UE1.1"));
		// Accent dans le code : SAÉ1.01 ← « sae1 », et « saé1 » retrouve le même module.
		mockMvc.perform(search("sae1", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(sae101.toString()))
			.andExpect(jsonPath("$[0].kind").value("sae"));
		mockMvc.perform(search("saé1", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$[0].id").value(sae101.toString()));
	}

	@Test
	void codeMatchesComeFirst() throws Exception {
		// Un module dont le titre contient « R1.01 » mais dont le code se trie avant (A1.00) : le code d'abord.
		insertModule(semesterShared, "A1.00", "Atelier autour de la R1.01", "RESSOURCE", 20);
		// Titre seul, code qui se trie après tout : toujours après les correspondances de code.
		insertModule(semesterShared, "Z9.99", "Révision de la r1.01", "SAE", 21);

		mockMvc.perform(search("R1.01", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(3)))
			.andExpect(jsonPath("$[0].code").value("R1.01"))
			.andExpect(jsonPath("$[1].code").value("A1.00"))
			.andExpect(jsonPath("$[2].code").value("Z9.99"));
	}

	@Test
	void tooShortQueryGives400() throws Exception {
		mockMvc.perform(search("r", semesterShared).with(asStudent(a)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(search("", semesterShared).with(asStudent(a)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		// Assez long avant le trim, trop court après.
		mockMvc.perform(search("  r  ", semesterShared).with(asStudent(a)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(search("    ", semesterShared).with(asStudent(a)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		// Trop long.
		mockMvc.perform(search("a".repeat(101), semesterShared).with(asStudent(a)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(search("a".repeat(100), semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
	}

	@Test
	void percentIsEscaped() throws Exception {
		// « % » compte pour un caractère littéral : seul le titre qui contient « 100% » est trouvé.
		mockMvc.perform(search("0%", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("R3.01"));
		// Deux jokers côte à côte ne ramènent pas tout le catalogue.
		mockMvc.perform(search("%%", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
	}

	@Test
	void otherSemesterGives404() throws Exception {
		// Semestre qui existe mais où A n'est pas inscrit (celui de B), semestre sans inscrit, semestre inconnu :
		// même 404, sans rien révéler.
		mockMvc.perform(search("secret", semesterOnlyB).with(asStudent(a)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		mockMvc.perform(search("secret", semesterNobody).with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(search("secret", UUID.randomUUID()).with(asStudent(a))).andExpect(status().isNotFound());
		// Étudiant sans aucune inscription.
		mockMvc.perform(search("r1.01", semesterShared).with(asStudent(c))).andExpect(status().isNotFound());
	}

	// --- caractères spéciaux et injection -----------------------------------------------------------------------

	@Test
	void underscoreIsEscaped() throws Exception {
		// Non échappé, « _1 » vaudrait « un caractère puis 1 » et trouverait UE1.1, R1.01, SAÉ1.01…
		mockMvc.perform(search("_1", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("X_1"));
		// Non échappé, « s_t » vaudrait « s, un caractère, t » et trouverait aussi « Réussite ».
		mockMvc.perform(search("s_t", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("X_1"));
	}

	@Test
	void backslashIsEscaped() throws Exception {
		// Un « \ » final non échappé ferait échouer LIKE (motif terminé par le caractère d'échappement) : 500.
		mockMvc.perform(search("c:\\", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("R3.02"));
		mockMvc.perform(search("\\%", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
	}

	@Test
	void sqlInjectionAttemptIsInert() throws Exception {
		mockMvc.perform(search("'; drop table ue; --", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
		mockMvc.perform(search("' or '1'='1", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
		assertThat(jdbc.sql("select count(*) from ue").query(Long.class).single()).isGreaterThan(0);
	}

	// --- résultats : trim, limite, tri, isolation ----------------------------------------------------------------

	@Test
	void surroundingSpacesAreTrimmed() throws Exception {
		mockMvc.perform(search("  algo  ", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("R1.05"));
	}

	@Test
	void noMatchGivesEmptyArray() throws Exception {
		mockMvc.perform(search("introuvable", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
	}

	@Test
	void resultsAreLimitedToTwentyInStableOrder() throws Exception {
		for (int i = 0; i < 25; i++) {
			insertModule(semesterShared, "L9.%02d".formatted(i), "Limite " + i, "RESSOURCE", 30 + i);
		}

		mockMvc.perform(search("limite", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(20)))
			.andExpect(jsonPath("$[0].code").value("L9.00"))
			.andExpect(jsonPath("$[19].code").value("L9.19"));
	}

	@Test
	void sameCodeIsOrderedByTitleThenIdSoOrderIsStable() throws Exception {
		insertModule(semesterShared, "D1.01", "Doublon B", "RESSOURCE", 40);
		insertModule(semesterShared, "D1.01", "Doublon A", "SAE", 41);

		mockMvc.perform(search("doublon", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].title").value("Doublon A"))
			.andExpect(jsonPath("$[1].title").value("Doublon B"));
	}

	@Test
	void hitsAreOnlyTheFourCatalogueFieldsNeverGrades() throws Exception {
		UUID evaluation = insertEvaluation(r101, "TP noté", "TP", LocalDate.of(2026, 10, 1), "1");
		insertGrade(a, evaluation, "NOTE", "17.5", NOW.minus(Duration.ofDays(30)));

		mockMvc.perform(search("r1.01", semesterShared).with(asStudent(a)))
			.andExpect(jsonPath("$[0]", aMapWithSize(4)))
			.andExpect(jsonPath("$[0].id").exists())
			.andExpect(jsonPath("$[0].kind").exists())
			.andExpect(jsonPath("$[0].code").exists())
			.andExpect(jsonPath("$[0].title").exists());
		// Les titres d'évaluation ne sont pas cherchés.
		mockMvc.perform(search("TP noté", semesterShared).with(asStudent(a))).andExpect(jsonPath("$", empty()));
	}

	@Test
	void catalogueOfAnotherSemesterIsNeverMixedIn() throws Exception {
		// A n'est pas inscrit à semesterOnlyB : rien de « Secret de B » dans ses résultats sur son propre semestre.
		mockMvc.perform(search("secret", semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
		// B, inscrit aux deux, les voit chacun dans leur semestre seulement.
		mockMvc.perform(search("secret", semesterOnlyB).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].code").value("UE3.1"));
		mockMvc.perform(search("secret", semesterShared).with(asStudent(b))).andExpect(jsonPath("$", empty()));
	}

	@Test
	void everyHitIdOpensItsDetailRoute() throws Exception {
		// Les ids renvoyés servent tels quels à GET /api/me/ues/{ueId} et GET /api/me/ressources/{id}.
		String ueId = firstHitId("UE1.1");
		String moduleId = firstHitId("R1.01");
		String saeId = firstHitId("sae1");

		mockMvc.perform(get("/api/me/ues/{id}", ueId).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("UE1.1"));
		mockMvc.perform(get("/api/me/ressources/{id}", moduleId).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("R1.01"));
		mockMvc.perform(get("/api/me/ressources/{id}", saeId).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("SAÉ1.01"));
	}

	// --- erreurs de paramètres et sécurité -----------------------------------------------------------------------

	@Test
	void missingSemesterIdGives400() throws Exception {
		mockMvc.perform(get(PATH).param("q", "algo").with(asStudent(a))).andExpect(status().isBadRequest());
		mockMvc.perform(get(PATH).param("q", "algo").param("semesterId", "pas-un-uuid").with(asStudent(a)))
			.andExpect(status().isBadRequest());
	}

	@Test
	void missingQueryGives400() throws Exception {
		mockMvc.perform(get(PATH).param("semesterId", semesterShared.toString()).with(asStudent(a)))
			.andExpect(status().isBadRequest());
	}

	@Test
	void accountWithoutStudentGets403() throws Exception {
		mockMvc.perform(search("algo", semesterShared).with(asStudent(unlinked)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(search("algo", semesterShared)).andExpect(status().isUnauthorized());
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	private String firstHitId(String q) throws Exception {
		String body = mockMvc.perform(search(q, semesterShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(body, "$[0].id");
	}

	private static MockHttpServletRequestBuilder search(String q, UUID semester) {
		return get(PATH).param("q", q).param("semesterId", semester.toString());
	}

}
