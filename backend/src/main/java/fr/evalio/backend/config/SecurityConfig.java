package fr.evalio.backend.config;

import java.time.Clock;
import java.util.List;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.common.web.RateLimitFilter;
import fr.evalio.backend.common.web.RateLimitProperties;
import fr.evalio.backend.features.auth.AccountStillValidFilter;
import fr.evalio.backend.features.auth.cas.CasLoginConfigurer;
import fr.evalio.backend.features.auth.cas.CasLoginController;
import fr.evalio.backend.features.user.AppUserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.ConcurrentSessionControlAuthenticationStrategy;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationException;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Configuration de sécurité HTTP commune à toute l'API.
 *
 * <ul>
 * <li>Tout est fermé par défaut ({@code denyAll()} en dernière règle) : une route oubliée est refusée, pas
 * exposée.</li>
 * <li>Les erreurs 401/403 sont écrites en ProblemDetail JSON, jamais de redirection 302 (un {@code fetch()} côté
 * front suivrait la redirection vers le CAS et recevrait du HTML cross-origin inexploitable).</li>
 * <li>Session par cookie ({@code EVALIO_SESSION}, voir {@code application.yml}), CSRF « SPA » : cookie
 * {@code XSRF-TOKEN} lisible en JS, recopié dans l'en-tête {@code X-XSRF-TOKEN}.</li>
 * <li>Login CAS de l'ENT ({@code /api/auth/cas/login}, retour sur {@code /login/cas}) branché via
 * {@link CasLoginConfigurer} quand {@code evalio.cas.enabled=true}.</li>
 * <li>{@code /api/me/**} réservé à {@code ROLE_STUDENT} (compte lié à un étudiant, voir
 * {@link fr.evalio.backend.features.auth.AccountProvisioner}), sauf {@code /api/me/features},
 * {@code /api/me/settings} et {@code /api/me/export} (tout utilisateur connecté) ;
 * {@code /api/admin/**} réservé à {@code ROLE_ADMIN}.</li>
 * <li>Déconnexion {@code POST /api/auth/logout} : 204 sans corps, session invalidée, cookies {@code EVALIO_SESSION}
 * et {@code XSRF-TOKEN} expirés. Durée de vie : 30 min d'inactivité ({@code server.servlet.session.timeout}) et 8 h
 * au maximum ({@link fr.evalio.backend.common.web.SessionMaxAgeFilter}).</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	/** Profil dans lequel le faux login {@code /api/dev/**} est exposé. Jamais en même temps que {@code prod}. */
	public static final String DEV_LOGIN_PROFILES = "dev & !prod";

	/** Nombre maximal de sessions simultanées par utilisateur. */
	public static final int MAXIMUM_SESSIONS = 1;

	/** Déconnexion, appelée en {@code POST} par le front (jeton CSRF obligatoire). */
	public static final String LOGOUT_PATH = "/api/auth/logout";

	/** Données de l'étudiant connecté, réservées à {@code ROLE_STUDENT}. */
	public static final String ME_PATH = "/api/me";

	/** Flags de fonctionnalités : tout utilisateur connecté, même sans étudiant lié. */
	public static final String ME_FEATURES_PATH = "/api/me/features";

	/**
	 * Réglages du compte (thème, notifications) : rattachés à {@code app_user}, pas à l'étudiant, donc ouverts à tout
	 * utilisateur connecté, même sans étudiant lié (un admin sans fiche peut choisir son thème).
	 */
	public static final String ME_SETTINGS_PATH = "/api/me/settings";

	/**
	 * Export RGPD : droit d'accès de tout titulaire de compte, y compris un admin sans étudiant lié (son compte et ses
	 * réglages sont aussi des données personnelles). Sans étudiant lié, l'export ne contient que le compte.
	 */
	public static final String ME_EXPORT_PATH = "/api/me/export";

	/** Nom du cookie de session par défaut du conteneur, si {@code server.servlet.session.cookie.name} est absent. */
	private static final String DEFAULT_SESSION_COOKIE = "JSESSIONID";

	/** Cookie CSRF écrit par {@code csrf.spa()} ({@code CookieCsrfTokenRepository}). */
	static final String CSRF_COOKIE = "XSRF-TOKEN";

	static final String ACTUATOR_PATHS = "/actuator/**";

	static final String CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";

	static final String PERMISSIONS_POLICY = "geolocation=(), camera=(), microphone=()";

	/**
	 * Chaîne dédiée aux endpoints Actuator (servis sur le port de management, 8081). Elle est sans état et accepte
	 * l'authentification HTTP Basic (scraping Prometheus) ; seul {@code /actuator/health/**} est public. Elle est
	 * séparée de la chaîne API pour que l'API n'accepte jamais d'authentification Basic.
	 */
	@Bean
	@Order(1)
	SecurityFilterChain actuator(
			HttpSecurity http,
			ProblemDetailAuthenticationEntryPoint entryPoint,
			ProblemDetailAccessDeniedHandler accessDeniedHandler) throws Exception {
		http
			.securityMatcher(ACTUATOR_PATHS)
			.authorizeHttpRequests(a -> a
				.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
				.anyRequest().authenticated())
			.httpBasic(b -> b.authenticationEntryPoint(entryPoint))
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.requestCache(c -> c.requestCache(new NullRequestCache()))
			.exceptionHandling(e -> e
				.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler))
			.headers(h -> h
				.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
				.frameOptions(f -> f.deny()));
		return http.build();
	}

	@Bean
	@Order(2)
	SecurityFilterChain api(
			HttpSecurity http,
			ProblemDetailAuthenticationEntryPoint entryPoint,
			ProblemDetailAccessDeniedHandler accessDeniedHandler,
			SessionRegistry sessionRegistry,
			Environment environment,
			ObjectProvider<UrlBasedCorsConfigurationSource> corsConfigurationSource,
			ObjectProvider<CasLoginConfigurer> casLoginConfigurer,
			ObjectProvider<AppUserRepository> appUserRepository,
			ObjectProvider<RateLimitProperties> rateLimitProperties,
			ObjectProvider<Clock> clock,
			ObjectProvider<MeterRegistry> meterRegistry,
			JsonMapper jsonMapper) throws Exception {
		boolean devLoginEnabled = environment.matchesProfiles(DEV_LOGIN_PROFILES);
		String sessionCookie = environment.getProperty("server.servlet.session.cookie.name", DEFAULT_SESSION_COOKIE);

		http
			.authorizeHttpRequests(a -> {
				// Les erreurs relayées vers /error par le conteneur ne doivent pas se transformer en 401/403.
				a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
				a.requestMatchers(CasLoginController.LOGIN_PATH, CasLoginConfigurer.CALLBACK_PATH, "/api/auth/csrf")
					.permitAll();
				// Traité (puis la chaîne arrêtée) par le LogoutFilter, avant toute règle d'autorisation : cette règle
				// documente que la déconnexion est ouverte aux anonymes (idempotente, 204 même sans session).
				a.requestMatchers(HttpMethod.POST, LOGOUT_PATH).permitAll();
				if (devLoginEnabled) {
					a.requestMatchers("/api/dev/**").permitAll();
				}
				a.requestMatchers("/api/admin/**").hasRole("ADMIN");
				// Données de l'étudiant connecté : réservé aux comptes liés à un étudiant ScoDoc (ROLE_STUDENT). Un
				// compte sans étudiant lié reçoit 403 STUDENT_NOT_FOUND (ProblemDetailAccessDeniedHandler). Les flags
				// ne dépendent pas d'un étudiant : ouverts à tout utilisateur connecté (admin sans fiche compris). Idem pour les
				// réglages, rattachés au compte (app_user) et non à l'étudiant.
				a.requestMatchers(ME_FEATURES_PATH, ME_SETTINGS_PATH, ME_EXPORT_PATH).authenticated();
				a.requestMatchers(ME_PATH, ME_PATH + "/**").hasRole("STUDENT");
				a.requestMatchers("/api/**").authenticated();
				a.anyRequest().denyAll();
			})
			.csrf(csrf -> csrf.spa())
			.sessionManagement(s -> s
				.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
				.sessionFixation(f -> f.changeSessionId())
				.maximumSessions(MAXIMUM_SESSIONS)
				.sessionRegistry(sessionRegistry)
				.expiredSessionStrategy(expiredSessionStrategy(entryPoint)))
			// Pas de « requête sauvegardée » : une API ne redirige pas après login, et on évite de créer une
			// session pour chaque appel anonyme refusé.
			.requestCache(c -> c.requestCache(new NullRequestCache()))
			// Pas de contrôleur : le LogoutFilter intercepte POST /api/auth/logout (après le CsrfFilter, donc sans
			// jeton CSRF valide → 403), exécute les LogoutHandler (cookies, jeton CSRF, contexte, session) puis
			// répond 204 au lieu de la redirection 302 par défaut vers /login?logout, que fetch() suivrait.
			// POST uniquement : un GET (lien, <img>) ne doit pas pouvoir déconnecter.
			.logout(l -> l
				.logoutRequestMatcher(PathPatternRequestMatcher.pathPattern(HttpMethod.POST, LOGOUT_PATH))
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
				.deleteCookies(sessionCookie, CSRF_COOKIE)
				.invalidateHttpSession(true)
				.clearAuthentication(true))
			.exceptionHandling(e -> e
				.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler))
			.headers(h -> h
				.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
				.frameOptions(f -> f.deny())
				.referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
				.httpStrictTransportSecurity(hsts -> hsts
					.includeSubDomains(true)
					.maxAgeInSeconds(31_536_000))
				.permissionsPolicyHeader(p -> p.policy(PERMISSIONS_POLICY)));

		// Filtre CAS (GET /login/cas?ticket=...) et Single Logout, avec la stratégie de session ci-dessus
		// (changeSessionId, maximumSessions), plus un LogoutHandler (URL de déconnexion de l'ENT, nettoyage du Single
		// Logout). Absent si evalio.cas.enabled=false : /login/cas n'authentifie alors rien.
		// Session d'un compte supprimé (purge) ou dont le lien étudiant a changé depuis le login : 401. Absent des
		// tranches @WebMvcTest, qui n'ont pas de dépôt JPA.
		AppUserRepository users = appUserRepository.getIfAvailable();
		if (users != null) {
			http.addFilterBefore(new AccountStillValidFilter(users, entryPoint), AuthorizationFilter.class);
		}

		// Limitation de débit (VEN-295) : après l'AuthorizationFilter pour connaître l'utilisateur (clé = userId, sinon
		// IP). Couvre aussi /api/auth/cas/login, public : permitAll laisse passer la requête jusqu'à ce filtre. Pas de
		// @Component sur le filtre, sinon il serait aussi enregistré dans le conteneur, hors Spring Security.
		http.addFilterAfter(new RateLimitFilter(
				rateLimitProperties.getIfAvailable(RateLimitProperties::defaults),
				clock.getIfAvailable(Clock::systemUTC),
				meterRegistry.getIfAvailable(SimpleMeterRegistry::new),
				jsonMapper), AuthorizationFilter.class);

		CasLoginConfigurer cas = casLoginConfigurer.getIfAvailable();
		if (cas != null) {
			http.with(cas, Customizer.withDefaults());
		}

		UrlBasedCorsConfigurationSource cors = corsConfigurationSource.getIfAvailable();
		if (cors != null) {
			http.cors(c -> c.configurationSource(cors));
		}
		else {
			// Hors dev, le front et l'API partagent la même origine : aucune requête cross-origin n'est acceptée.
			http.cors(AbstractHttpConfigurer::disable);
		}
		return http.build();
	}

	@Bean
	SessionRegistry sessionRegistry() {
		return new SessionRegistryImpl();
	}

	/** Publie la destruction des sessions HTTP pour que le {@link SessionRegistry} libère les places. */
	@Bean
	static HttpSessionEventPublisher httpSessionEventPublisher() {
		return new HttpSessionEventPublisher();
	}

	/**
	 * Stratégie à appliquer lors d'une authentification faite « à la main » (hors filtres Spring Security, ex.
	 * faux login de dev) : même comportement que celui configuré dans la chaîne (limite de sessions, nouvel
	 * identifiant de session contre la fixation, enregistrement dans le registre).
	 */
	@Bean
	SessionAuthenticationStrategy sessionAuthenticationStrategy(SessionRegistry sessionRegistry) {
		ConcurrentSessionControlAuthenticationStrategy concurrent = new ConcurrentSessionControlAuthenticationStrategy(
				sessionRegistry);
		concurrent.setMaximumSessions(MAXIMUM_SESSIONS);
		return new CompositeSessionAuthenticationStrategy(List.of(
				concurrent,
				new ChangeSessionIdAuthenticationStrategy(),
				new RegisterSessionAuthenticationStrategy(sessionRegistry)));
	}

	/** Session expirée car l'utilisateur s'est reconnecté ailleurs : 401 JSON plutôt qu'un texte brut en 200. */
	private static SessionInformationExpiredStrategy expiredSessionStrategy(
			ProblemDetailAuthenticationEntryPoint entryPoint) {
		return event -> entryPoint.commence(event.getRequest(), event.getResponse(),
				new SessionAuthenticationException("Session expirée"));
	}

}
