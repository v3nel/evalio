package fr.evalio.backend.config;

import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.features.auth.cas.CasLogoutHandler;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.NullRequestCache;

/**
 * Description OpenAPI de l'API (VEN-296) : titre, version, cookie de session, réponses d'erreur ProblemDetail
 * partagées ({@code #/components/responses/...}, référencées par {@code @ApiResponse(ref = ...)} dans les contrôleurs)
 * et la déconnexion, qui n'est pas une route MVC (c'est le {@code LogoutFilter} de Spring Security).
 *
 * <p>
 * La génération ({@code /v3/api-docs}) et Swagger UI ne sont actifs qu'en profil {@code dev}
 * ({@code springdoc.*.enabled} dans {@code application-dev.yml}, {@code false} ailleurs). Sans eux ces beans sont
 * inertes ; {@link DevDocsSecurity} ouvre en plus leurs URL sans authentification, en dev seulement : partout
 * ailleurs la chaîne API les refuse ({@code denyAll} en dernière règle).
 */
@Configuration
public class OpenApiConfig {

	/** Version du contrat, à ne pas confondre avec celle du build : elle ne change que si l'API change. */
	public static final String API_VERSION = "0.1.0";

	/** Nom du schéma de sécurité (cookie de session). */
	public static final String SESSION_SCHEME = "session";

	public static final String PROBLEM_SCHEMA = "ProblemDetail";

	public static final String BAD_REQUEST = "BadRequest";

	public static final String UNAUTHORIZED = "Unauthorized";

	public static final String FORBIDDEN = "Forbidden";

	public static final String NOT_FOUND = "NotFound";

	public static final String CONFLICT = "Conflict";

	public static final String TAG_AUTH = "Authentification";

	@Bean
	OpenAPI evalioOpenApi() {
		return new OpenAPI()
			.info(new Info()
				.title("Evalio API")
				.version(API_VERSION)
				.description("""
						API REST d'Evalio (notes des étudiants du BUT, synchronisées depuis ScoDoc).

						**Authentification** : cookie de session `EVALIO_SESSION`, ouvert par la connexion CAS de l'ENT \
						(en dev : `GET /api/dev/login?as=...`, dans un autre onglet).

						**CSRF** : les requêtes `POST`, `PATCH`, `PUT` et `DELETE` doivent porter l'en-tête \
						`X-XSRF-TOKEN`, recopié du cookie `XSRF-TOKEN` posé par `GET /api/auth/csrf`.

						**Erreurs** : toutes les réponses d'erreur sont des `application/problem+json` (RFC 9457) avec \
						un champ `code` stable (voir le schéma `ProblemDetail`).

						Le contrat côté client est décrit dans `docs/contrat-api.md`."""))
			.servers(List.of(new Server().url("/").description("Serveur courant")))
			.tags(List.of(
					new Tag().name(TAG_AUTH).description("Connexion CAS, jeton CSRF, déconnexion"),
					new Tag().name("Profil").description("Profil de l'étudiant connecté et réglages du compte"),
					new Tag().name("Semestres").description("Semestres de l'étudiant"),
					new Tag().name("Notes").description("Ressources, SAÉ, UE et tableau de bord"),
					new Tag().name("Recherche").description("Recherche dans le catalogue du semestre"),
					new Tag().name("Fonctionnalités").description("Feature flags d'interface"),
					new Tag().name("Administration").description("Synchronisation, état, audit et purge RGPD (ROLE_ADMIN)")))
			.components(new Components()
				.addSecuritySchemes(SESSION_SCHEME, new SecurityScheme()
					.type(SecurityScheme.Type.APIKEY)
					.in(SecurityScheme.In.COOKIE)
					.name("EVALIO_SESSION")
					.description("Session ouverte par la connexion CAS (ou `/api/dev/login` en dev)."))
				.addSchemas(PROBLEM_SCHEMA, problemDetailSchema())
				.addResponses(BAD_REQUEST, problem("Requête invalide (`code` VALIDATION ou INVALID_REDIRECT), "
						+ "`errors[]` liste les champs fautifs."))
				.addResponses(UNAUTHORIZED, problem("Non authentifié ou session expirée (`code` UNAUTHENTICATED)."))
				.addResponses(FORBIDDEN, problem("Accès refusé : rôle manquant (FORBIDDEN), compte sans étudiant lié "
						+ "(STUDENT_NOT_FOUND) ou jeton CSRF absent ou invalide (CSRF)."))
				.addResponses(NOT_FOUND, problem("Ressource inconnue, ou qui n'appartient pas à l'étudiant (`code` "
						+ "NOT_FOUND, même réponse dans les deux cas)."))
				.addResponses(CONFLICT, problem("Conflit avec l'état courant (`code` CONFLICT ou SYNC_RUNNING).")))
			.addSecurityItem(new SecurityRequirement().addList(SESSION_SCHEME));
	}

	/**
	 * {@code POST /api/auth/logout} est traité par le {@code LogoutFilter} de {@code SecurityConfig}, sans
	 * contrôleur : springdoc ne le voit pas, on le déclare ici.
	 */
	@Bean
	OpenApiCustomizer logoutCustomizer() {
		return openApi -> openApi.path(SecurityConfig.LOGOUT_PATH, new PathItem().post(new Operation()
			.addTagsItem(TAG_AUTH)
			.operationId("logout")
			.summary("Déconnexion")
			.description("Ferme la session, expire les cookies `EVALIO_SESSION` et `XSRF-TOKEN`. Idempotent : 204 "
					+ "même sans session. Exige le jeton CSRF.")
			.security(List.of())
			.responses(new ApiResponses()
				.addApiResponse("204", new ApiResponse()
					.description("Déconnecté. Si le CAS est actif, l'en-tête `" + CasLogoutHandler.LOGOUT_URL_HEADER
							+ "` porte l'URL de déconnexion de l'ENT, vers laquelle envoyer le navigateur.")
					.addHeaderObject(CasLogoutHandler.LOGOUT_URL_HEADER, new Header()
						.description("URL de déconnexion du CAS (absent si le CAS est désactivé)")
						.schema(new StringSchema())))
				.addApiResponse("403", new ApiResponse().$ref("#/components/responses/" + FORBIDDEN)))));
	}

	/**
	 * Ordre stable, indépendant de l'ordre de découverte des contrôleurs : routes, schémas et codes de réponse triés.
	 * Le contrat exporté ({@code docs/openapi.json}) ne bouge donc que si l'API bouge. Les champs d'un schéma gardent
	 * l'ordre du {@code record} (celui de {@code types.ts}).
	 */
	@Bean
	OpenApiCustomizer sortingCustomizer() {
		return openApi -> {
			if (openApi.getPaths() != null) {
				Paths sorted = new Paths();
				new TreeMap<>(openApi.getPaths()).forEach(sorted::addPathItem);
				openApi.setPaths(sorted);
				openApi.getPaths().values().forEach(item -> item.readOperations().forEach(operation -> {
					if (operation.getResponses() != null) {
						ApiResponses responses = new ApiResponses();
						new TreeMap<>(operation.getResponses()).forEach(responses::addApiResponse);
						operation.setResponses(responses);
					}
				}));
			}
			Components components = openApi.getComponents();
			if (components != null && components.getSchemas() != null) {
				components.setSchemas(new TreeMap<>(components.getSchemas()));
			}
		};
	}

	private static ApiResponse problem(String description) {
		return new ApiResponse()
			.description(description)
			.content(new Content().addMediaType("application/problem+json",
					new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA))));
	}

	/** {@code ProblemDetail} (RFC 9457) tel que produit par {@code ProblemDetails} : plus {@code code}, {@code message}. */
	private static Schema<?> problemDetailSchema() {
		StringSchema code = new StringSchema();
		code.description("Code d'erreur stable, à utiliser côté client plutôt que `title` ou `detail`.");
		code.setEnum(Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
		ObjectSchema errorItem = new ObjectSchema();
		errorItem.addProperty("field", new StringSchema());
		errorItem.addProperty("message", new StringSchema());
		errorItem.setRequired(List.of("field", "message"));
		ObjectSchema problem = new ObjectSchema();
		problem.description("Erreur au format RFC 9457 (Problem Details).");
		problem.addProperty("type", new StringSchema().description("URN de l'erreur, `urn:evalio:error:<code>`."));
		problem.addProperty("title", new StringSchema());
		problem.addProperty("status", new IntegerSchema());
		problem.addProperty("detail", new StringSchema());
		problem.addProperty("instance", new StringSchema().description("Chemin de la requête."));
		problem.addProperty("code", code);
		problem.addProperty("message", new StringSchema().description("Copie de `detail`, en français."));
		problem.addProperty("errors", new ArraySchema().items(errorItem)
			.description("Présent pour VALIDATION seulement : un élément par champ fautif."));
		problem.setRequired(List.of("type", "title", "status", "detail", "code", "message"));
		return problem;
	}

	/**
	 * Ouvre {@code /v3/api-docs} et Swagger UI sans authentification, <strong>en profil {@code dev} seulement</strong>
	 * (même condition que le faux login : jamais si {@code prod} est aussi actif). Chaîne dédiée, devant celle de
	 * l'API ({@code @Order(0)}) : hors dev elle n'existe pas, et ces URL tombent dans le {@code denyAll()} de la chaîne
	 * API (401 anonyme). Elle ne couvre que ces chemins en {@code GET}/{@code HEAD} ; rien de l'API réelle.
	 */
	@Configuration
	@Profile(SecurityConfig.DEV_LOGIN_PROFILES)
	static class DevDocsSecurity {

		static final String[] DOC_PATHS = { "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html",
				"/swagger-ui/**" };

		@Bean
		@Order(0)
		SecurityFilterChain apiDocs(HttpSecurity http) throws Exception {
			http
				.securityMatcher(DOC_PATHS)
				.authorizeHttpRequests(a -> a
					.requestMatchers(HttpMethod.GET, "/**").permitAll()
					.requestMatchers(HttpMethod.HEAD, "/**").permitAll()
					.anyRequest().denyAll())
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.requestCache(c -> c.requestCache(new NullRequestCache()));
			return http.build();
		}

	}

}
