package fr.evalio.backend.security;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.security.CoveredRoutes.Access;
import fr.evalio.backend.security.CoveredRoutes.Route;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Isolation A contre B et anti-IDOR (issue 28) : un étudiant ne lit <strong>jamais</strong> les données d'un autre,
 * quelle que soit la route ou l'identifiant manipulé. Vraie base PostgreSQL, vraie chaîne de sécurité, vrais
 * principaux (et non {@code @WithMockUser}, qui ne prouverait rien sur le filtrage par {@code studentId}).
 *
 * <p>
 * Les routes testées viennent de {@link CoveredRoutes} : {@link #everyStudentRouteHasAnIsolationCase()} échoue si une
 * route de données étudiantes n'a pas de cas ici, c'est ce qui empêche une future route d'échapper à ces tests. Chaque
 * test est joué <strong>dans les deux sens</strong> (A lit B, puis B lit A).
 *
 * <ul>
 * <li>{@link #studentCannotReachResourcesOfAnotherStudent()} : chaque route avec les identifiants d'un autre étudiant
 * (semestre, UE, module) donne 404 {@code NOT_FOUND}, comme pour une ressource qui n'existe pas (404 et non 403 :
 * ne pas révéler l'existence) ;</li>
 * <li>{@link #noResponseContainsAnythingFromAnotherStudent()} : toutes les routes {@code GET /api/me/**} avec les
 * identifiants de l'étudiant connecté ne renvoient rien de l'autre, vérifié sur le corps brut ;</li>
 * <li>l'export, le seuil de promo, la recherche et les paramètres usurpés ont leur test.</li>
 * </ul>
 */
class IsolationIT extends IsolationTestData {

	/** Identifiants envoyés à une route : un semestre, une UE, un module et un terme de recherche. */
	private record Ids(UUID semester, UUID ue, UUID module, String query) {
	}

	/** Une route qui prend des identifiants du client : comment construire l'URL à partir d'{@link Ids}. */
	private record Probe(String routeKey, Function<Ids, String> url) {
	}

	private static final List<Probe> PROBES = List.of(
			new Probe("GET /api/me/dashboard", i -> "/api/me/dashboard?semesterId=" + i.semester()),
			new Probe("GET /api/me/ues", i -> "/api/me/ues?semesterId=" + i.semester()),
			new Probe("GET /api/me/ues/{id}", i -> "/api/me/ues/" + i.ue()),
			new Probe("GET /api/me/ressources", i -> "/api/me/ressources?semesterId=" + i.semester()),
			new Probe("GET /api/me/ressources/{id}", i -> "/api/me/ressources/" + i.module()),
			new Probe("GET /api/me/search", i -> "/api/me/search?q=" + i.query() + "&semesterId=" + i.semester()));

	/** Routes {@code GET} qui ne prennent aucun identifiant du client : tout vient du principal. */
	private static final Set<String> WITHOUT_CLIENT_IDENTIFIER = Set.of(
			"GET /api/me",
			"GET /api/me/semesters",
			"GET /api/me/features",
			"GET /api/me/settings",
			"GET /api/me/export",
			"GET /api/me/test-principal");

	/** Routes qui modifient l'état et ne sont pas des {@code GET} : testées à part. */
	private static final Set<String> MUTATING = Set.of("PATCH /api/me/settings");

	// --- inventaire ------------------------------------------------------------------------------------------------

	@Test
	void everyStudentRouteHasAnIsolationCase() {
		Set<String> uncovered = new TreeSet<>();
		Set<String> covered = new TreeSet<>(WITHOUT_CLIENT_IDENTIFIER);
		PROBES.forEach(p -> covered.add(p.routeKey()));
		covered.addAll(MUTATING);
		for (Route route : CoveredRoutes.ALL) {
			if ((route.access() == Access.STUDENT || route.access() == Access.ACCOUNT)
					&& !covered.contains(route.key())) {
				uncovered.add(route.key());
			}
		}
		assertThat(uncovered)
			.as("routes de données étudiantes sans cas d'isolation : ajoute-les à PROBES, WITHOUT_CLIENT_IDENTIFIER"
					+ " ou MUTATING dans IsolationIT")
			.isEmpty();

		Set<String> known = new TreeSet<>();
		CoveredRoutes.ALL.forEach(r -> known.add(r.key()));
		assertThat(covered).as("cas d'isolation pour des routes absentes de CoveredRoutes").isSubsetOf(known);
	}

	// --- A contre B avec les ids de B -----------------------------------------------------------------------------

	@Test
	void studentCannotReachResourcesOfAnotherStudent() throws Exception {
		List<String> failures = new ArrayList<>();
		// A et B s'inscrivent chacun à un semestre que l'autre ne suit pas : ids de B pour A, ids de A pour B.
		expectNotFound(failures, "A -> ids de B", sideA(), ids(sideB()));
		expectNotFound(failures, "B -> ids de A", sideB(), ids(sideA()));
		// C est un étudiant lié mais sans inscription : même les ressources partagées par A et B lui sont fermées.
		Ids shared = new Ids(semesterShared, ueShared, moduleShared, "Initiation");
		expectNotFound(failures, "C -> semestre partagé", account("C", c), shared);
		expectNotFound(failures, "C -> ids de B", account("C", c), ids(sideB()));
		expectNotFound(failures, "C -> ids de A", account("C", c), ids(sideA()));
		// Un semestre qui existe mais que personne ne suit, et des ids qui n'existent pas.
		expectNotFound(failures, "A -> semestre sans inscrit", sideA(),
				new Ids(semesterNobody, UUID.randomUUID(), UUID.randomUUID(), "Initiation"));
		expectNotFound(failures, "A -> ids inexistants", sideA(),
				new Ids(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Initiation"));
		assertThat(failures).as("requêtes qui ne donnent pas 404 NOT_FOUND").isEmpty();
	}

	@Test
	void studentCannotUseAnIdOfTheWrongKind() throws Exception {
		// L'id d'un module passé comme id d'UE (et l'inverse) : rien à voir avec une confusion entre tables.
		mockMvc.perform(get("/api/me/ues/" + moduleShared).with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/me/ressources/" + ueShared).with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/me/ues/" + semesterShared).with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/me/ressources/" + a.studentId()).with(asStudent(a)))
			.andExpect(status().isNotFound());
	}

	@Test
	void notOwnedAndNonExistentResourcesAreIndistinguishable() throws Exception {
		// Pas d'oracle d'existence : « existe mais pas à toi » et « n'existe pas » donnent la même réponse.
		for (Probe probe : PROBES) {
			Map<String, Object> notOwned = problem(probe, sideA(), ids(sideB()));
			Map<String, Object> missing = problem(probe, sideA(),
					new Ids(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "secret"));
			assertThat(notOwned).as(probe.routeKey()).isEqualTo(missing).containsEntry("status", 404);
		}
	}

	// --- rien de B dans les réponses de A -------------------------------------------------------------------------

	@Test
	void noResponseContainsAnythingFromAnotherStudent() throws Exception {
		for (Side viewer : List.of(sideA(), sideB())) {
			Side other = viewer == sideA() ? sideB() : sideA();
			List<String> failures = new ArrayList<>();
			StringBuilder everything = new StringBuilder();
			for (String url : urlsWithOwnIds(viewer)) {
				MockHttpServletResponse response = perform(url, viewer);
				String body = response.getContentAsString(StandardCharsets.UTF_8);
				if (response.getStatus() != 200 || body.isBlank()) {
					failures.add(url + " -> " + response.getStatus() + " (200 attendu, corps non vide)");
				}
				for (String secret : other.secrets()) {
					if (body.contains(secret)) {
						failures.add(viewer.label() + " " + url + " contient une donnée de " + other.label() + " : "
								+ secret);
					}
				}
				everything.append(body);
			}
			assertThat(failures).as("réponses de %s", viewer.label()).isEmpty();
			// Sanity : les réponses contiennent bien les données de l'étudiant lui-même, sans quoi les absences
			// ci-dessus ne prouveraient rien.
			assertThat(everything.toString())
				.as("les réponses de %s contiennent ses propres données", viewer.label())
				.contains(viewer.firstName(), viewer.lastName(), viewer.nip(), viewer.titles().get(1),
						viewer.grades().get(0));
		}
	}

	@Test
	void routesCoverEveryGetRouteOfTheStudentApi() {
		// urlsWithOwnIds() doit appeler toutes les routes GET /api/me/** de CoveredRoutes, sans exception.
		Set<String> called = new TreeSet<>(WITHOUT_CLIENT_IDENTIFIER);
		PROBES.forEach(p -> called.add(p.routeKey()));
		Set<String> getRoutes = new TreeSet<>();
		for (Route route : CoveredRoutes.ALL) {
			if (route.method().equals("GET")
					&& (route.access() == Access.STUDENT || route.access() == Access.ACCOUNT)) {
				getRoutes.add(route.key());
			}
		}
		assertThat(called).containsAll(getRoutes);
	}

	@Test
	void searchNeverFindsTheCatalogOfAnotherStudent() throws Exception {
		// Dans le semestre partagé, aucun terme propre à B ne trouve quoi que ce soit pour A (et inversement).
		for (String term : List.of("secret", "R3.99", "Bruno", "UE3.1")) {
			mockMvc.perform(get("/api/me/search?q=" + term + "&semesterId=" + semesterShared).with(asStudent(a)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
		}
		for (String term : List.of("secret", "R2.99", "Alice", "UE2.1")) {
			mockMvc.perform(get("/api/me/search?q=" + term + "&semesterId=" + semesterShared).with(asStudent(b)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
		}
		// Sanity : la même recherche, dans son propre semestre, trouve bien le module de l'étudiant.
		mockMvc.perform(get("/api/me/search?q=secret&semesterId=" + semesterOnlyA).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].title").value("Module secret d'Alice"));
	}

	@Test
	void identifiersSuppliedByTheClientAreIgnored() throws Exception {
		// Un studentId / userId passé en paramètre ne change rien : l'identité vient du principal, jamais de la requête.
		String tampering = "&studentId=" + b.studentId() + "&userId=" + b.userId() + "&student=" + b.studentId();
		List<String> failures = new ArrayList<>();
		for (String url : urlsWithOwnIds(sideA())) {
			String separator = url.contains("?") ? "" : "?x=1";
			String plain = perform(url, sideA()).getContentAsString(StandardCharsets.UTF_8);
			MockHttpServletResponse forged = perform(url + separator + tampering, sideA());
			if (forged.getStatus() != 200 || !plain.equals(forged.getContentAsString(StandardCharsets.UTF_8))) {
				failures.add(url);
			}
		}
		assertThat(failures).as("routes dont la réponse change avec un studentId usurpé").isEmpty();
	}

	// --- export, seuil de promo, réglages --------------------------------------------------------------------------

	@Test
	void exportOfAContainsNothingFromB() throws Exception {
		for (Side viewer : List.of(sideA(), sideB())) {
			Side other = viewer == sideA() ? sideB() : sideA();
			String body = perform("/api/me/export", viewer).getContentAsString(StandardCharsets.UTF_8);
			assertThat(body)
				.as("l'export de %s n'est pas vide", viewer.label())
				.contains(viewer.firstName(), viewer.lastName(), viewer.nip(), viewer.grades().get(0));
			assertThat(other.secrets())
				.as("export de %s : rien de %s", viewer.label(), other.label())
				.noneMatch(body::contains);
		}
	}

	@Test
	void promoAggregatesBelowThresholdAreNull() throws Exception {
		// Seuil par défaut : evalio.privacy.min-group-size = 5. ScoDoc publie une moyenne de promo calculée sur 4
		// étudiants seulement : elle permettrait de retrouver la note d'un camarade, on ne la montre pas.
		jdbc.sql("""
				update official_average set promo_avg = 15.55, promo_count = 4
				where scope = 'MODULE' and module_id = :m""")
			.param("m", moduleShared)
			.update();

		for (Side viewer : List.of(sideA(), sideB())) {
			mockMvc.perform(get("/api/me/ressources/" + moduleShared).with(asStudent(viewer.account())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.promotionAverage").doesNotExist())
				// L'effectif non plus : 4 est lui-même l'information qu'on protège.
				.andExpect(jsonPath("$.promotionCount").value(0));
			// Et nulle part ailleurs dans l'API, ni sous forme d'export.
			for (String url : urlsWithOwnIds(viewer)) {
				assertThat(perform(url, viewer).getContentAsString(StandardCharsets.UTF_8))
					.as("%s pour %s", url, viewer.label())
					.doesNotContain("15.55", "15,55");
			}
		}

		// Sanity : à l'effectif minimal, la même valeur est affichée : le null ci-dessus vient bien du seuil.
		jdbc.sql("update official_average set promo_count = 5 where scope = 'MODULE' and module_id = :m")
			.param("m", moduleShared)
			.update();
		mockMvc.perform(get("/api/me/ressources/" + moduleShared).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.promotionAverage").value(15.55))
			.andExpect(jsonPath("$.promotionCount").value(5));
	}

	@Test
	void patchSettingsOnlyChangesTheSettingsOfTheCaller() throws Exception {
		// Au départ : A (clair, notifications) et B (sombre, sans notifications).
		patchSettings(a, "{\"theme\":\"system\",\"notifyOnNewGrade\":false}").andExpect(status().isOk());
		assertThat(settingsOf(a)).containsEntry("theme", "system").containsEntry("notify_on_new_grade", false);
		assertThat(settingsOf(b)).containsEntry("theme", "dark").containsEntry("notify_on_new_grade", false);

		// Un userId dans le corps est refusé (champ inconnu), pas obéi ; sans lui, seul B change.
		patchSettings(b, "{\"theme\":\"light\",\"userId\":\"" + a.userId() + "\"}")
			.andExpect(status().isBadRequest());
		assertThat(settingsOf(a)).containsEntry("theme", "system");
		assertThat(settingsOf(b)).containsEntry("theme", "dark");
		patchSettings(b, "{\"theme\":\"light\"}").andExpect(status().isOk());
		assertThat(settingsOf(a)).containsEntry("theme", "system");
		assertThat(settingsOf(b)).containsEntry("theme", "light");
	}

	// --- helpers ---------------------------------------------------------------------------------------------------

	private ResultActions patchSettings(Account caller, String json) throws Exception {
		return mockMvc.perform(withCsrf(patch("/api/me/settings")).with(asStudent(caller))
			.contentType("application/json")
			.content(json));
	}

	private Map<String, Object> settingsOf(Account account) {
		return jdbc.sql("select theme, notify_on_new_grade from user_settings where user_id = :u")
			.param("u", account.userId())
			.query()
			.singleRow();
	}

	/** Un compte sans {@link Side} (C : aucune donnée propre) pour réutiliser les mêmes helpers. */
	private Side account(String label, Account account) {
		return new Side(account, label, "", "", "", "", "", semesterNobody, semesterNobody, semesterNobody, List.of(),
				List.of());
	}

	/** Les ids qui n'appartiennent qu'à {@code side} ; la recherche vise son module secret. */
	private static Ids ids(Side side) {
		return new Ids(side.semesterOnly(), side.ueOnly(), side.moduleOnly(), "secret");
	}

	private void expectNotFound(List<String> failures, String scenario, Side viewer, Ids ids) throws Exception {
		for (Probe probe : PROBES) {
			String url = probe.url().apply(ids);
			MockHttpServletResponse response = perform(url, viewer);
			String code = response.getStatus() == 404 ? JsonPath.read(
					response.getContentAsString(StandardCharsets.UTF_8), "$.code") : "-";
			if (response.getStatus() != 404 || !"NOT_FOUND".equals(code)) {
				failures.add(scenario + " : " + url + " -> " + response.getStatus() + " " + code);
			}
		}
	}

	/** Réponse (statut, code, titre, détail) de la route pour ces ids, sans ce qui varie d'une requête à l'autre. */
	private Map<String, Object> problem(Probe probe, Side viewer, Ids ids) throws Exception {
		MockHttpServletResponse response = perform(probe.url().apply(ids), viewer);
		String body = response.getContentAsString(StandardCharsets.UTF_8);
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put("status", response.getStatus());
		Map<String, Object> json = JsonPath.read(body, "$");
		for (String field : List.of("code", "title", "detail", "type")) {
			fields.put(field, json.get(field));
		}
		return fields;
	}

	/** Toutes les routes {@code GET /api/me/**} avec les ids de l'étudiant : les siens, puis ceux du semestre partagé. */
	private List<String> urlsWithOwnIds(Side viewer) {
		List<String> urls = new ArrayList<>();
		Ids own = ids(viewer);
		Ids shared = new Ids(semesterShared, ueShared, moduleShared, "Initiation");
		for (Probe probe : PROBES) {
			urls.add(probe.url().apply(own));
			urls.add(probe.url().apply(shared));
		}
		urls.addAll(WITHOUT_CLIENT_IDENTIFIER.stream().map(key -> key.substring("GET ".length())).sorted().toList());
		return urls;
	}

	private MockHttpServletResponse perform(String url, Side viewer) throws Exception {
		MvcResult result = mockMvc.perform(get(url).with(asStudent(viewer.account()))).andReturn();
		return result.getResponse();
	}

}
