package fr.evalio.backend.security;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.features.auth.PrincipalTestController;
import fr.evalio.backend.features.auth.cas.CasLoginController;

/**
 * <strong>La</strong> liste des routes {@code /api/**} de l'application et de la règle d'accès qui s'y applique,
 * partagée par {@link RouteInventoryTest}, {@link AccessRulesIT} et {@link IsolationIT} (issue 28).
 *
 * <p>
 * C'est ce qui rend l'inventaire utile : {@link RouteInventoryTest} compare cette liste aux routes réellement
 * déclarées dans le code ({@code RequestMappingHandlerMapping} et analyse des contrôleurs), et les deux autres
 * classes <em>itèrent</em> dessus (une route « couverte » est donc une route réellement testée, pas seulement
 * listée). Une nouvelle route {@code /api/**} fait échouer {@link RouteInventoryTest} tant qu'elle n'est pas ajoutée
 * ici, avec son niveau d'accès ({@link Access}) ; l'ajouter ici la soumet automatiquement aux tests d'accès
 * ({@link AccessRulesIT}) et, si elle lit des données d'étudiant, impose un cas dans {@link IsolationIT}.
 *
 * <p>
 * Les motifs sont normalisés : toute variable de chemin s'écrit {@code {id}} (voir {@link #normalize(String)}), un
 * renommage de variable n'est donc pas un changement de route.
 */
public final class CoveredRoutes {

	/** Qui a le droit d'appeler la route (règles de {@code SecurityConfig}). */
	public enum Access {

		/** Ouverte aux anonymes. */
		PUBLIC,

		/** Tout utilisateur connecté, même sans étudiant lié ({@code /api/me/features}, réglages, export). */
		ACCOUNT,

		/** Compte lié à un étudiant ({@code ROLE_STUDENT}) : {@code /api/me/**} sauf les routes {@link #ACCOUNT}. */
		STUDENT,

		/** Administrateurs ({@code ROLE_ADMIN}) : {@code /api/admin/**}. */
		ADMIN

	}

	/** Où la route existe, pour que l'inventaire sache où la chercher. */
	public enum Presence {

		/** Déclarée par un contrôleur de l'application, présente dans le contexte de test standard. */
		MAPPED,

		/** Déclarée par un contrôleur des sources de test uniquement ({@link PrincipalTestController}). */
		TEST_ONLY,

		/**
		 * Déclarée par un contrôleur de l'application mais absent du contexte de test standard (profil {@code dev},
		 * {@code evalio.cas.enabled=false}) : testée par {@code CasLoginIT} et {@code DevLoginIT}.
		 */
		CONDITIONAL,

		/** Servie par un filtre de sécurité (aucun contrôleur) : la déconnexion. */
		FILTER

	}

	/**
	 * @param method méthode HTTP
	 * @param pattern motif normalisé
	 * @param access niveau d'accès exigé
	 * @param presence où la route existe
	 */
	public record Route(String method, String pattern, Access access, Presence presence) {

		/** Clé d'inventaire : {@code GET /api/me/ues/{id}}. */
		public String key() {
			return method + " " + pattern;
		}

		/** Chemin concret : chaque variable est remplacée par un UUID aléatoire (une ressource qui n'existe pas). */
		public String concretePath() {
			String path = pattern;
			while (path.contains("{id}")) {
				path = path.replaceFirst(Pattern.quote("{id}"), UUID.randomUUID().toString());
			}
			return path;
		}

		/** Vrai pour une méthode qui modifie l'état : soumise à la protection CSRF. */
		public boolean isMutating() {
			return !method.equals("GET") && !method.equals("HEAD") && !method.equals("OPTIONS");
		}

		/** Vrai si la route existe dans le contexte de test standard et peut donc être appelée par MockMvc. */
		public boolean isReachableInTestContext() {
			return presence == Presence.MAPPED || presence == Presence.TEST_ONLY || presence == Presence.FILTER;
		}

	}

	/** Une variable de chemin : {@code {ueId}}, {@code {id}}, {@code {name:.+}}… */
	private static final Pattern PATH_VARIABLE = Pattern.compile("\\{[^}]*}");

	public static final List<Route> ALL = List.of(
			// Ouvertes aux anonymes.
			new Route("GET", "/api/auth/csrf", Access.PUBLIC, Presence.MAPPED),
			new Route("GET", CasLoginController.LOGIN_PATH, Access.PUBLIC, Presence.CONDITIONAL),
			new Route("POST", SecurityConfig.LOGOUT_PATH, Access.PUBLIC, Presence.FILTER),
			new Route("GET", "/api/dev/login", Access.PUBLIC, Presence.CONDITIONAL),

			// Tout utilisateur connecté.
			new Route("GET", SecurityConfig.ME_FEATURES_PATH, Access.ACCOUNT, Presence.MAPPED),
			new Route("GET", SecurityConfig.ME_SETTINGS_PATH, Access.ACCOUNT, Presence.MAPPED),
			new Route("PATCH", SecurityConfig.ME_SETTINGS_PATH, Access.ACCOUNT, Presence.MAPPED),
			new Route("GET", SecurityConfig.ME_EXPORT_PATH, Access.ACCOUNT, Presence.MAPPED),

			// Données de l'étudiant connecté.
			new Route("GET", SecurityConfig.ME_PATH, Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/semesters", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/dashboard", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/ues", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/ues/{id}", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/ressources", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/ressources/{id}", Access.STUDENT, Presence.MAPPED),
			new Route("GET", "/api/me/search", Access.STUDENT, Presence.MAPPED),
			// Contrôleur des sources de test : se comporte comme un contrôleur /api/me/** (voir sa Javadoc).
			new Route("GET", PrincipalTestController.PATH, Access.STUDENT, Presence.TEST_ONLY),

			// Administration.
			new Route("POST", "/api/admin/sync", Access.ADMIN, Presence.MAPPED),
			new Route("GET", "/api/admin/sync/runs", Access.ADMIN, Presence.MAPPED),
			new Route("GET", "/api/admin/sync/runs/{id}", Access.ADMIN, Presence.MAPPED),
			new Route("GET", "/api/admin/status", Access.ADMIN, Presence.MAPPED),
			new Route("GET", "/api/admin/audit", Access.ADMIN, Presence.MAPPED),
			new Route("POST", "/api/admin/retention/purge", Access.ADMIN, Presence.MAPPED),
			// Contrôleur des sources de test (même fichier que ci-dessus), sous /api/admin/**.
			new Route("GET", "/api/admin/test-ping", Access.ADMIN, Presence.TEST_ONLY));

	private CoveredRoutes() {
	}

	/** {@code /api/me/ues/{ueId}} devient {@code /api/me/ues/{id}} : le nom de la variable n'est pas la route. */
	public static String normalize(String pattern) {
		return PATH_VARIABLE.matcher(pattern).replaceAll("{id}");
	}

	public static String key(String method, String pattern) {
		return method + " " + normalize(pattern);
	}

	public static List<Route> withAccess(Access access) {
		return ALL.stream().filter(r -> r.access() == access).toList();
	}

}
