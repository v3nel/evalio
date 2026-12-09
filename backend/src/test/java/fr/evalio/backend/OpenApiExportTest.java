package fr.evalio.backend;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat OpenAPI de l'API (VEN-296) : génère {@code /v3/api-docs} (profil {@code dev}, comme en local), vérifie que
 * toutes les routes de l'étude y sont, avec leurs réponses d'erreur et leurs champs, puis écrit
 * {@code docs/openapi.json} à la racine du dépôt. Le fichier est commité ; la CI échoue s'il n'est pas à jour
 * ({@code git diff --exit-code docs/openapi.json} après le build).
 *
 * <p>
 * Exclus du contrat exporté : le faux login ({@code /api/dev/**}, profil dev : visible dans Swagger UI mais pas un
 * contrat) et les routes de {@code PrincipalTestController} ({@code @Hidden}). Le CAS est activé pour que
 * {@code /api/auth/cas/login} (contrôleur conditionnel) soit documenté.
 *
 * <p>
 * Les listes de champs sont recopiées de {@code packages/shared/src/types.ts} (branche
 * {@code ven-302/web-ecrans-figma-api-reelle}) : elles vérifient que le <em>document OpenAPI</em> a les mêmes champs,
 * dans le même ordre, que le front ; les tests {@code *DtoTest} font la même chose sur les classes Java. Les écarts
 * de nullabilité connus sont dans {@code docs/contrat-api.md}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
		"evalio.cas.enabled=true",
		"springdoc.paths-to-exclude=/api/dev/**"
})
@AutoConfigureMockMvc
@ActiveProfiles({ "dev", "test" })
class OpenApiExportTest {

	/** Routes à documenter (celles de l'étude, plus l'export RGPD de VEN-291). */
	private static final List<String> ROUTES = List.of(
			"/api/me", "/api/me/features", "/api/me/settings", "/api/me/semesters", "/api/me/ressources",
			"/api/me/ressources/{id}", "/api/me/ues", "/api/me/ues/{ueId}", "/api/me/dashboard", "/api/me/search",
			"/api/me/export",
			"/api/auth/csrf", "/api/auth/cas/login", "/api/auth/logout",
			"/api/admin/sync", "/api/admin/sync/runs", "/api/admin/sync/runs/{id}", "/api/admin/status",
			"/api/admin/audit", "/api/admin/retention/purge");

	/** Routes publiques : pas de 401 (le cookie de session n'est pas exigé). */
	private static final Set<String> PUBLIC_ROUTES = Set.of("/api/auth/csrf", "/api/auth/cas/login",
			"/api/auth/logout");

	/** Ouvertes à tout utilisateur connecté (sans ROLE_STUDENT) : 401 mais pas de 403 « compte sans étudiant ». */
	private static final Set<String> ANY_USER_ROUTES = Set.of("/api/me/features", "/api/me/settings",
			"/api/me/export");

	private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

	@Autowired
	private MockMvc mockMvc;

	private static JsonNode api;

	private static String exported;

	@Test
	void allRoutesOfTheStudyAreDocumentedAndExported() throws Exception {
		JsonNode paths = api().get("paths");

		assertThat(paths.propertyNames()).containsAll(ROUTES);
		// Rien d'autre : ni faux login, ni routes de test.
		assertThat(paths.propertyNames()).doesNotContain("/api/dev/login", "/api/me/test-principal",
				"/api/admin/test-ping");
		assertThat(paths.propertyNames()).allMatch(p -> p.startsWith("/api/"));

		export();
	}

	@Test
	void everyOperationIsTaggedSummarizedAndHasAUniqueId() throws Exception {
		Set<String> tags = new HashSet<>();
		api().get("tags").forEach(t -> tags.add(t.get("name").asString()));
		Set<String> ids = new HashSet<>();
		List<String> problems = new ArrayList<>();
		operations().forEach((route, operation) -> {
			if (operation.path("tags").size() != 1 || !tags.contains(operation.path("tags").get(0).asString())) {
				problems.add(route + " : tag absent ou non déclaré");
			}
			if (operation.path("summary").asString().isBlank()) {
				problems.add(route + " : summary absent");
			}
			if (!ids.add(operation.path("operationId").asString())) {
				problems.add(route + " : operationId absent ou en double");
			}
		});

		assertThat(problems).isEmpty();
	}

	@Test
	void errorResponsesAreDocumentedAsProblemDetail() throws Exception {
		Map<String, JsonNode> operations = operations();
		List<String> problems = new ArrayList<>();
		operations.forEach((route, operation) -> {
			String path = route.substring(route.indexOf(' ') + 1);
			JsonNode responses = operation.get("responses");
			if (!PUBLIC_ROUTES.contains(path) && !responses.has("401")) {
				problems.add(route + " : 401 manquant");
			}
			boolean forbiddenExpected = !PUBLIC_ROUTES.contains(path)
					&& (!ANY_USER_ROUTES.contains(path) || route.startsWith("PATCH"));
			if (forbiddenExpected && !responses.has("403")) {
				problems.add(route + " : 403 manquant");
			}
		});
		assertThat(problems).isEmpty();

		// Les codes d'erreur propres à chaque route.
		assertThat(operations.get("GET /api/me/dashboard").get("responses").propertyNames())
			.contains("200", "304", "400", "404");
		assertThat(operations.get("GET /api/me/ues/{ueId}").get("responses").propertyNames()).contains("400", "404");
		assertThat(operations.get("GET /api/admin/sync/runs/{id}").get("responses").propertyNames())
			.contains("400", "404");
		assertThat(operations.get("POST /api/admin/sync").get("responses").propertyNames()).contains("202", "409");
		assertThat(operations.get("POST /api/admin/retention/purge").get("responses").propertyNames())
			.contains("400", "404", "409");
		assertThat(operations.get("PATCH /api/me/settings").get("responses").propertyNames())
			.contains("400", "403");
		assertThat(operations.get("GET /api/me/search").get("responses").propertyNames()).contains("400", "404");

		// Une réponse d'erreur partagée est un problem+json de schéma ProblemDetail.
		JsonNode notFound = api().at("/components/responses/NotFound/content/application~1problem+json/schema");
		assertThat(notFound.get("$ref").asString()).isEqualTo("#/components/schemas/ProblemDetail");
		assertThat(api().at("/components/schemas/ProblemDetail/properties/code/enum").valueStream()
			.map(JsonNode::asString)).contains("VALIDATION", "NOT_FOUND", "STUDENT_NOT_FOUND", "SYNC_RUNNING");
		assertThat(operations.get("GET /api/me/dashboard").at("/responses/404/$ref").asString())
			.isEqualTo("#/components/responses/NotFound");
	}

	@Test
	void dtoSchemasHaveTheSameFieldsAsTypesTsInTheSameOrder() throws Exception {
		// Recopié de packages/shared/src/types.ts ; ModuleDetail et UeDetail « extends » : champs du parent d'abord.
		List<String> moduleSummary = List.of("id", "code", "title", "kind", "coefficient", "average", "ueContributions");
		List<String> ueSummary = List.of("id", "code", "title", "average", "status", "ects");
		Map<String, List<String>> expected = Map.ofEntries(
				Map.entry("StudentProfile", List.of("firstName", "lastName", "email", "nip", "formation", "group",
						"campus", "currentSemesterId")),
				Map.entry("Semester", List.of("id", "code", "label", "academicYear", "startDate", "endDate",
						"isCurrent")),
				Map.entry("GradeValue", List.of("status", "score", "maxScore")),
				Map.entry("UeContribution", List.of("ueId", "code", "title", "coefficient")),
				Map.entry("Evaluation", List.of("id", "title", "type", "date", "coefficient", "grade", "isNew",
						"publishedAt", "weightInModule")),
				Map.entry("ModuleSummary", moduleSummary),
				Map.entry("ModuleDetail", concat(moduleSummary, List.of("semesterId", "evaluations",
						"countedEvaluations", "totalEvaluations", "absencesAsZero", "promotionAverage",
						"promotionCount", "weightedFormula"))),
				Map.entry("UeSummary", ueSummary),
				Map.entry("UeDetail", concat(ueSummary, List.of("semesterId", "modules", "totalCoefficient",
						"weightedFormula", "upcomingEvaluations"))),
				// Écart n°1 : types.ts n'a pas encore averageInUe (UeDetail.modules y est un ModuleSummary[]).
				Map.entry("UeModuleSummary", concat(moduleSummary, List.of("averageInUe"))),
				Map.entry("UpcomingEvaluation", List.of("id", "label", "date", "moduleId", "moduleCode",
						"moduleTitle", "moduleKind", "weightInModule", "ueCoefficient", "currentModuleAverage")),
				Map.entry("RecentGrade", List.of("evaluationId", "moduleId", "moduleCode", "moduleTitle",
						"evaluationTitle", "type", "date", "grade", "isNew")),
				Map.entry("EvolutionPoint", List.of("date", "average")),
				Map.entry("Dashboard", List.of("semester", "overallAverage", "ueAverages", "recentGrades",
						"lastSyncAt", "source", "evolution", "attention")),
				Map.entry("Attention", List.of("ueId", "ueCode", "pointsMissing")),
				Map.entry("UserSettings", List.of("theme", "notifyOnNewGrade")),
				Map.entry("SearchHit", List.of("id", "kind", "code", "title")));

		JsonNode schemas = api().at("/components/schemas");
		expected.forEach((name, fields) -> assertThat(schemas.path(name).path("properties").propertyNames())
			.as("schéma %s", name)
			.containsExactlyElementsOf(fields));
	}

	@Test
	void knownNullabilityAndEnumGapsWithTypesTsAreDocumented() throws Exception {
		JsonNode schemas = api().at("/components/schemas");

		// Champs « T | null » côté Java alors que types.ts les type T (écarts listés dans docs/contrat-api.md).
		assertThat(typesOf(schemas, "StudentProfile", "group")).containsExactlyInAnyOrder("string", "null");
		assertThat(typesOf(schemas, "StudentProfile", "currentSemesterId")).contains("null");
		assertThat(typesOf(schemas, "Evaluation", "date")).containsExactlyInAnyOrder("string", "null");
		assertThat(typesOf(schemas, "Dashboard", "lastSyncAt")).contains("null");
		assertThat(typesOf(schemas, "UeModuleSummary", "averageInUe")).contains("null");
		assertThat(typesOf(schemas, "GradeValue", "score")).contains("null");
		// Non nuls : jamais « null », le front peut s'y fier.
		assertThat(typesOf(schemas, "UeSummary", "ects")).containsExactly("number");
		assertThat(typesOf(schemas, "UpcomingEvaluation", "date")).containsExactly("string");
		assertThat(typesOf(schemas, "RecentGrade", "date")).containsExactly("string");
		assertThat(schemas.at("/Evaluation/required").valueStream().map(JsonNode::asString))
			.contains("id", "type", "grade", "isNew")
			.doesNotContain("date", "publishedAt", "weightInModule");
		// Valeurs des unions TypeScript, plus AUTRE pour EvaluationType.
		assertThat(enumOf(schemas, "Evaluation", "type")).containsExactly("TP", "DS", "Projet", "Soutenance", "AUTRE");
		assertThat(enumOf(schemas, "GradeValue", "status")).containsExactly("NOTE", "ABS", "ABJ", "DISP", "ATT");
		assertThat(enumOf(schemas, "ModuleSummary", "kind")).containsExactly("RESSOURCE", "SAE");
		assertThat(enumOf(schemas, "UeSummary", "status")).containsExactly("validee", "en_cours", "non_validee");
		assertThat(enumOf(schemas, "SearchHit", "kind")).containsExactly("ue", "ressource", "sae");
		assertThat(enumOf(schemas, "UserSettings", "theme")).containsExactly("light", "dark", "system");
		assertThat(enumOf(schemas, "Dashboard", "source")).containsExactly("SCODOC");
	}

	@Test
	void docsAreOpenWithoutLoginInDevButTheApiStaysClosed() throws Exception {
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
		mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
		// La chaîne des docs n'ouvre rien d'autre, et rien d'autre qu'en lecture.
		mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/admin/status")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/v3/api-docs")).andExpect(status().is4xxClientError());
	}

	private JsonNode api() throws Exception {
		if (api == null) {
			String body = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()
				.getResponse().getContentAsString(StandardCharsets.UTF_8);
			api = MAPPER.readTree(body);
			exported = MAPPER.writeValueAsString(api) + "\n";
		}
		assertThat(api.get("openapi").asString()).startsWith("3.1");
		assertThat(api.at("/info/title").asString()).isEqualTo("Evalio API");
		return api;
	}

	/** Une entrée par opération, clé « METHODE /chemin ». */
	private Map<String, JsonNode> operations() throws Exception {
		Map<String, JsonNode> operations = new java.util.TreeMap<>();
		api().get("paths").properties().forEach(path -> path.getValue().properties().forEach(op -> {
			if (Set.of("get", "post", "put", "patch", "delete").contains(op.getKey())) {
				operations.put(op.getKey().toUpperCase() + " " + path.getKey(), op.getValue());
			}
		}));
		return operations;
	}

	private static List<String> typesOf(JsonNode schemas, String schema, String field) {
		JsonNode type = schemas.path(schema).path("properties").path(field).path("type");
		List<String> types = new ArrayList<>();
		if (type.isArray()) {
			type.forEach(t -> types.add(t.asString()));
		}
		else {
			types.add(type.asString());
		}
		return types;
	}

	private static List<String> enumOf(JsonNode schemas, String schema, String field) {
		return schemas.path(schema).path("properties").path(field).path("enum").valueStream()
			.map(JsonNode::asString)
			.toList();
	}

	private static List<String> concat(List<String> a, List<String> b) {
		List<String> all = new ArrayList<>(a);
		all.addAll(b);
		return all;
	}

	/** Écrit {@code docs/openapi.json} (racine du dépôt) s'il a changé : appelé par le premier test, après contrôle. */
	private static void export() throws IOException {
		Path docs = Path.of("").toAbsolutePath().getParent().resolve("docs");
		Path file = docs.resolve("openapi.json");
		Files.createDirectories(docs);
		if (!Files.exists(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(exported)) {
			Files.writeString(file, exported, StandardCharsets.UTF_8);
		}
	}

}
