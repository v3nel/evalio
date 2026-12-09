package fr.evalio.backend.security;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.auth.dev.DevLoginController;
import fr.evalio.backend.security.CoveredRoutes.Access;
import fr.evalio.backend.security.CoveredRoutes.Presence;
import fr.evalio.backend.security.CoveredRoutes.Route;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Règles d'accès de toute l'API (issue 28), routes tirées de {@link CoveredRoutes} : chaque route y est jouée avec
 * chaque type d'appelant, avec la vraie chaîne de sécurité.
 *
 * <table>
 * <caption>Réponse attendue selon la route et l'appelant</caption>
 * <tr><th>Route</th><th>Anonyme</th><th>Étudiant</th><th>Compte sans étudiant (admin)</th><th>Admin</th></tr>
 * <tr><td>{@link Access#PUBLIC}</td><td>ouverte</td><td>-</td><td>-</td><td>-</td></tr>
 * <tr><td>{@link Access#ACCOUNT}</td><td>401</td><td>200</td><td>200</td><td>200</td></tr>
 * <tr><td>{@link Access#STUDENT}</td><td>401</td><td>200</td><td>403 {@code STUDENT_NOT_FOUND}</td><td>idem</td></tr>
 * <tr><td>{@link Access#ADMIN}</td><td>401</td><td>403</td><td>-</td><td>accès</td></tr>
 * </table>
 *
 * <p>
 * Les méthodes qui modifient l'état exigent en plus un jeton CSRF (403 {@code CSRF} sans lui). Les cas d'isolation
 * entre étudiants sont dans {@link IsolationIT}.
 */
class AccessRulesIT extends IsolationTestData {

	@Autowired
	private ApplicationContext context;

	@Autowired
	private Environment environment;

	// --- anonymes --------------------------------------------------------------------------------------------------

	@Test
	void anonymousGets401EverywhereExceptPublicRoutes() throws Exception {
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() == Access.PUBLIC) {
				continue;
			}
			// Le jeton CSRF est fourni : sans lui, une méthode qui modifie l'état répondrait 403 avant toute règle
			// d'autorisation et masquerait le 401 qu'on veut vérifier (le CSRF a son propre test plus bas).
			MockHttpServletResponse response = mockMvc.perform(withCsrf(build(route))).andReturn().getResponse();
			if (response.getStatus() != 401 || !"UNAUTHENTICATED".equals(code(response))) {
				failures.add(route.key() + " -> " + response.getStatus());
			}
		}
		assertThat(failures).as("routes qui ne répondent pas 401 UNAUTHENTICATED à un anonyme").isEmpty();
	}

	@Test
	void publicRoutesAreOpenToAnonymous() throws Exception {
		mockMvc.perform(get("/api/auth/csrf")).andExpect(status().isNoContent()).andExpect(cookie().exists("XSRF-TOKEN"));
		// La déconnexion est idempotente : 204 même sans session (avec le jeton CSRF, voir plus bas).
		mockMvc.perform(withCsrf(request(HttpMethod.POST, "/api/auth/logout"))).andExpect(status().isNoContent());
	}

	@Test
	void everythingElseIsClosedByDefault() throws Exception {
		// Une route oubliée est refusée, pas exposée : /api/** inconnue et chemin hors /api donnent 401 à un
		// anonyme, et jamais 200.
		for (String path : List.of("/api/me/unknown", "/api/admin/unknown", "/api/unknown", "/unknown", "/")) {
			mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
		}
		// Connecté : 404 pour /api/** inconnue (pas de contenu), 403 pour /api/admin/**.
		mockMvc.perform(get("/api/unknown").with(asStudent(a))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/admin/unknown").with(asStudent(a))).andExpect(status().isForbidden());
	}

	// --- étudiants et administrateurs -----------------------------------------------------------------------------

	@Test
	void studentGets403OnAdminRoutes() throws Exception {
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() != Access.ADMIN) {
				continue;
			}
			MockHttpServletResponse response = mockMvc.perform(withCsrf(build(route)).with(asStudent(a)))
				.andReturn()
				.getResponse();
			if (response.getStatus() != 403 || !"FORBIDDEN".equals(code(response))) {
				failures.add(route.key() + " -> " + response.getStatus());
			}
		}
		assertThat(failures).as("routes admin qui ne répondent pas 403 FORBIDDEN à un étudiant").isEmpty();
		// Un refus ne déclenche rien : ni synchronisation ni purge n'ont été lancées, aucune trace d'audit.
		assertThat(count("sync_run")).isZero();
		assertThat(count("audit_log")).isZero();
	}

	@Test
	void adminIsLetThroughOnAdminRoutes() throws Exception {
		// Routes en lecture seule uniquement : POST /api/admin/sync et /retention/purge ont leurs propres tests.
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() != Access.ADMIN || route.isMutating()) {
				continue;
			}
			int status = mockMvc.perform(build(route).with(asStudent(unlinked))).andReturn().getResponse().getStatus();
			// 200, ou 404 pour une ressource inconnue : l'important est de ne pas être arrêté par la sécurité.
			if (status == 401 || status == 403) {
				failures.add(route.key() + " -> " + status);
			}
		}
		assertThat(failures).as("routes admin refusées à un administrateur").isEmpty();
	}

	// --- compte sans étudiant lié ---------------------------------------------------------------------------------

	@Test
	void userWithoutStudentGets403StudentNotFoundOnStudentRoutes() throws Exception {
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() != Access.STUDENT) {
				continue;
			}
			MockHttpServletResponse response = mockMvc.perform(withCsrf(build(route)).with(asStudent(unlinked)))
				.andReturn()
				.getResponse();
			if (response.getStatus() != 403 || !"STUDENT_NOT_FOUND".equals(code(response))) {
				failures.add(route.key() + " -> " + response.getStatus());
			}
		}
		assertThat(failures).as("routes étudiantes qui ne répondent pas 403 STUDENT_NOT_FOUND").isEmpty();
	}

	@Test
	void userWithoutStudentCanUseAccountRoutes() throws Exception {
		// Flags, réglages et export (flag allumé) appartiennent au compte, pas à l'étudiant : 200 pour un admin sans fiche.
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() != Access.ACCOUNT) {
				continue;
			}
			for (Account caller : List.of(unlinked, a)) {
				MockHttpServletResponse response = mockMvc.perform(withCsrf(build(route)).with(asStudent(caller)))
					.andReturn()
					.getResponse();
				if (response.getStatus() != 200) {
					failures.add(route.key() + " -> " + response.getStatus());
				}
			}
		}
		assertThat(failures).as("routes de compte refusées").isEmpty();
	}

	@Test
	void sessionOfAnAccountLinkedToAnotherStudentIsRejected() throws Exception {
		// Principal fabriqué : le compte de A mais l'étudiant de B. AccountStillValidFilter compare avec la base : 401,
		// y compris sur les routes de compte (jamais de lecture avec le studentId de quelqu'un d'autre).
		EvalioPrincipal forged = EvalioPrincipal.of(a.userId(), b.studentId(), "forged", false);
		RequestPostProcessor asForged = authentication(
				UsernamePasswordAuthenticationToken.authenticated(forged, null, forged.getAuthorities()));
		List<String> failures = new ArrayList<>();
		for (Route route : reachable()) {
			if (route.access() != Access.STUDENT && route.access() != Access.ACCOUNT) {
				continue;
			}
			int status = mockMvc.perform(withCsrf(build(route)).with(asForged)).andReturn().getResponse().getStatus();
			if (status != 401) {
				failures.add(route.key() + " -> " + status);
			}
		}
		assertThat(failures).as("routes qui acceptent un principal dont l'étudiant n'est pas celui du compte").isEmpty();
	}

	// --- CSRF ------------------------------------------------------------------------------------------------------

	@Test
	void mutatingRoutesRejectRequestsWithoutCsrfToken() throws Exception {
		List<String> failures = new ArrayList<>();
		List<Route> mutating = CoveredRoutes.ALL.stream().filter(Route::isMutating).filter(Route::isReachableInTestContext).toList();
		// Garde-fou : il y a bien des routes à tester (PATCH réglages, POST admin, POST déconnexion).
		assertThat(mutating).extracting(Route::key)
			.contains("PATCH /api/me/settings", "POST /api/admin/sync", "POST /api/admin/retention/purge",
					"POST /api/auth/logout");
		for (Route route : mutating) {
			RequestPostProcessor caller = switch (route.access()) {
				case ADMIN -> asStudent(unlinked);
				case ACCOUNT, STUDENT -> asStudent(a);
				case PUBLIC -> null;
			};
			// Sans jeton, avec un cookie sans en-tête, et avec un en-tête qui ne correspond pas au cookie.
			List<Supplier<MockHttpServletRequestBuilder>> attempts = List.of(
					() -> build(route),
					() -> build(route).cookie(new Cookie("XSRF-TOKEN", "cookie-sans-entete")),
					() -> build(route).cookie(new Cookie("XSRF-TOKEN", "valeur-du-cookie"))
						.header("X-XSRF-TOKEN", "valeur-differente"));
			for (Supplier<MockHttpServletRequestBuilder> attempt : attempts) {
				// Chaque variante en étant connecté (sauf la déconnexion, ouverte à tous), puis en anonyme.
				for (RequestPostProcessor who : caller == null ? new RequestPostProcessor[] { null }
						: new RequestPostProcessor[] { caller, null }) {
					MockHttpServletResponse response = mockMvc.perform(who == null ? attempt.get() : attempt.get().with(who))
						.andReturn()
						.getResponse();
					if (response.getStatus() != 403 || !"CSRF".equals(code(response))) {
						failures.add(route.key() + (who == null ? " (anonyme)" : "") + " -> " + response.getStatus());
					}
				}
			}
		}
		assertThat(failures).as("routes qui acceptent une requête sans jeton CSRF").isEmpty();
		assertThat(count("sync_run")).isZero();
		assertThat(count("audit_log")).isZero();
		Object theme = jdbc.sql("select theme from user_settings where user_id = :u")
			.param("u", a.userId())
			.query()
			.singleRow()
			.get("theme");
		assertThat(theme).as("le PATCH sans jeton n'a rien modifié").isEqualTo("light");
	}

	// --- faux login de dev ---------------------------------------------------------------------------------------

	@Test
	void devLoginIsAbsentOutsideDev() throws Exception {
		assertThat(environment.matchesProfiles("dev")).as("ce contexte n'est pas le profil dev").isFalse();
		assertThat(context.getBeanNamesForType(DevLoginController.class)).isEmpty();

		// Anonyme : /api/dev/** n'est pas ouvert hors dev, donc 401 comme tout /api/** ; connecté : 404, rien n'y répond.
		mockMvc.perform(get("/api/dev/login").param("as", "alice")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/dev/login").param("as", "alice").with(asStudent(a))).andExpect(status().isNotFound());
		// Le profil prod est couvert par DevLoginDisabledInProdTest (contexte démarré en prod).
	}

	// --- helpers ---------------------------------------------------------------------------------------------------

	/** Routes déclarées par un contrôleur de ce contexte (ni contrôleur conditionnel absent, ni route de filtre). */
	private static List<Route> reachable() {
		return CoveredRoutes.ALL.stream()
			.filter(r -> r.presence() == Presence.MAPPED || r.presence() == Presence.TEST_ONLY)
			.toList();
	}

	/** Requête vers la route, avec un corps quand la méthode en veut un. */
	private static MockHttpServletRequestBuilder build(Route route) {
		MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(route.method()), route.concretePath());
		if (route.method().equals("PATCH")) {
			builder.contentType("application/json").content("{\"theme\":\"dark\"}");
		}
		return builder;
	}

	private static String code(MockHttpServletResponse response) throws Exception {
		String body = response.getContentAsString(StandardCharsets.UTF_8);
		if (body.isBlank()) {
			return "";
		}
		Map<String, Object> json = JsonPath.read(body, "$");
		return String.valueOf(json.get("code"));
	}

	private int count(String table) {
		return jdbc.sql("select count(*) from " + table).query(Integer.class).single();
	}

}
