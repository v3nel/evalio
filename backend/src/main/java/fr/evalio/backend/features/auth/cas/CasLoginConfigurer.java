package fr.evalio.backend.features.auth.cas;

import org.apereo.cas.client.session.SessionMappingStorage;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.cas.ServiceProperties;
import org.springframework.security.cas.authentication.CasAuthenticationProvider;
import org.springframework.security.cas.web.CasAuthenticationFilter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.LogoutConfigurer;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.Assert;

/**
 * Branche le CAS dans la chaîne de sécurité de l'API ({@code http.with(casLoginConfigurer, ...)} dans
 * {@code SecurityConfig}) : {@link CasAuthenticationFilter} sur {@code GET /login/cas} et
 * {@link CasSingleLogoutFilter}, et ajoute {@link CasLogoutHandler} à la déconnexion locale.
 *
 * <p>
 * Un configurer plutôt qu'un simple {@code http.addFilter(...)} pour récupérer, au moment de {@link #configure},
 * la {@link SessionAuthenticationStrategy} construite par {@code sessionManagement()} : un filtre ajouté « à la main »
 * garde sinon sa stratégie par défaut, qui ne fait rien. C'est elle qui change l'identifiant de session à la
 * connexion (protection contre la fixation), applique {@code maximumSessions(1)} et renouvelle le jeton CSRF.
 */
public final class CasLoginConfigurer extends AbstractHttpConfigurer<CasLoginConfigurer, HttpSecurity> {

	public static final String CALLBACK_PATH = "/login/cas";

	private final ServiceProperties serviceProperties;

	private final CasAuthenticationProvider authenticationProvider;

	private final SessionMappingStorage sessionMappingStorage;

	private final CasLogoutHandler logoutHandler;

	CasLoginConfigurer(ServiceProperties serviceProperties, CasAuthenticationProvider authenticationProvider,
			SessionMappingStorage sessionMappingStorage, CasLogoutHandler logoutHandler) {
		this.serviceProperties = serviceProperties;
		this.authenticationProvider = authenticationProvider;
		this.sessionMappingStorage = sessionMappingStorage;
		this.logoutHandler = logoutHandler;
	}

	/**
	 * Dans {@code init()} et non {@code configure()} : le {@code LogoutFilter} est construit pendant le
	 * {@code configure()} du {@link LogoutConfigurer}, qui précède celui-ci (configurer ajouté plus tôt).
	 */
	@Override
	@SuppressWarnings("unchecked")
	public void init(HttpSecurity http) {
		LogoutConfigurer<HttpSecurity> logout = http.getConfigurer(LogoutConfigurer.class);
		Assert.state(logout != null, "logout() doit être configuré dans la chaîne qui porte le CAS");
		logout.addLogoutHandler(logoutHandler);
	}

	@Override
	public void configure(HttpSecurity http) {
		SessionAuthenticationStrategy sessionStrategy = http.getSharedObject(SessionAuthenticationStrategy.class);
		Assert.state(sessionStrategy != null, "sessionManagement() doit être configuré dans la chaîne qui porte le CAS");

		CasAuthenticationFilter casFilter = new CasAuthenticationFilter();
		casFilter.setRequiresAuthenticationRequestMatcher(
				PathPatternRequestMatcher.pathPattern(HttpMethod.GET, CALLBACK_PATH));
		casFilter.setServiceProperties(serviceProperties);
		casFilter.setAuthenticationManager(new ProviderManager(authenticationProvider));
		casFilter.setSessionAuthenticationStrategy(sessionStrategy);
		SecurityContextRepository contextRepository = http.getSharedObject(SecurityContextRepository.class);
		if (contextRepository != null) {
			casFilter.setSecurityContextRepository(contextRepository);
		}
		casFilter.setAuthenticationSuccessHandler(new CasLoginSuccessHandler());
		casFilter.setAuthenticationFailureHandler(new CasLoginFailureHandler());

		// postProcess : injecte l'ApplicationEventPublisher (événements d'authentification) et appelle
		// afterPropertiesSet().
		http.addFilter(postProcess(casFilter));
		http.addFilterBefore(new CasSingleLogoutFilter(CALLBACK_PATH, sessionMappingStorage), CsrfFilter.class);
	}

}
