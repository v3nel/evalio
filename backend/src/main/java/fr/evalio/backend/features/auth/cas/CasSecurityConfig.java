package fr.evalio.backend.features.auth.cas;

import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.net.URLConnection;
import java.time.Duration;
import java.util.List;

import fr.evalio.backend.config.EvalioProperties;
import org.apereo.cas.client.ssl.HttpURLConnectionFactory;
import org.apereo.cas.client.ssl.HttpsURLConnectionFactory;
import org.apereo.cas.client.validation.Cas30ServiceTicketValidator;
import org.apereo.cas.client.validation.TicketValidator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.cas.ServiceProperties;
import org.springframework.security.cas.authentication.CasAssertionAuthenticationToken;
import org.springframework.security.cas.authentication.CasAuthenticationProvider;
import org.springframework.security.cas.web.CasAuthenticationEntryPoint;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.AuthenticationUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.util.StringUtils;

/**
 * Beans du login CAS de l'ENT, actifs si {@code evalio.cas.enabled=true} (prod ; en dev on utilise le faux login).
 *
 * <p>
 * Flux : (1) {@code GET /api/auth/cas/login} redirige vers {@code <server-url>/login?service=<service-url>} ; (2)
 * l'étudiant saisit son mot de passe chez le CAS, jamais chez Evalio ; (3) le CAS renvoie le navigateur sur
 * {@code /login/cas?ticket=ST-...} ; (4) Evalio valide le ticket de serveur à serveur
 * ({@code <server-url>/p3/serviceValidate}) et ouvre la session.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(CasSecurityConfig.ENABLED_PROPERTY)
public class CasSecurityConfig {

	public static final String ENABLED_PROPERTY = "evalio.cas.enabled";

	static final String ROLE_STUDENT = "ROLE_STUDENT";

	/** URL de retour : doit être identique à l'enregistrement CAS (DSI) et à celle envoyée à la validation. */
	@Bean
	ServiceProperties serviceProperties(EvalioProperties props) {
		ServiceProperties serviceProperties = new ServiceProperties();
		serviceProperties.setService(props.cas().serviceUrl());
		return serviceProperties;
	}

	@Bean
	CasAuthenticationEntryPoint casEntryPoint(EvalioProperties props, ServiceProperties serviceProperties) {
		CasAuthenticationEntryPoint entryPoint = new CasAuthenticationEntryPoint();
		entryPoint.setLoginUrl(serverUrl(props) + "/login");
		entryPoint.setServiceProperties(serviceProperties);
		// Sinon response.encodeURL() peut ajouter ";jsessionid=..." à l'URL de service : elle ne correspondrait plus
		// à l'enregistrement CAS, et l'identifiant de session fuiterait dans une URL.
		entryPoint.setEncodeServiceUrlWithSessionId(false);
		return entryPoint;
	}

	/** Protocole CAS 3 ({@code /p3/serviceValidate}) : renvoie aussi les attributs, contrairement au CAS 2. */
	@Bean
	Cas30ServiceTicketValidator ticketValidator(EvalioProperties props) {
		Cas30ServiceTicketValidator validator = new Cas30ServiceTicketValidator(serverUrl(props));
		validator.setURLConnectionFactory(
				new TimeoutURLConnectionFactory(props.cas().validationTimeout(), new HttpsURLConnectionFactory()));
		return validator;
	}

	/**
	 * Provisoire : tout compte CAS valide devient un étudiant, sans rien persister. L'issue 15 (VEN-281) remplace ce
	 * bean par le provisionnement d'un {@code AppUser} (rôles réels, compte bloqué, etc.).
	 */
	@Bean
	AuthenticationUserDetailsService<CasAssertionAuthenticationToken> casUserDetailsService() {
		return token -> new User(token.getAssertion().getPrincipal().getName(), "",
				List.of(new SimpleGrantedAuthority(ROLE_STUDENT)));
	}

	@Bean
	CasSessionMappingStorage casSessionMappingStorage() {
		return new CasSessionMappingStorage();
	}

	@Bean
	CasLoginConfigurer casLoginConfigurer(ServiceProperties serviceProperties, TicketValidator ticketValidator,
			AuthenticationUserDetailsService<CasAssertionAuthenticationToken> casUserDetailsService,
			CasSessionMappingStorage casSessionMappingStorage, EvalioProperties props) {
		return new CasLoginConfigurer(serviceProperties,
				casAuthenticationProvider(serviceProperties, ticketValidator, casUserDetailsService, props),
				casSessionMappingStorage, new CasLogoutHandler(casLogoutUrl(props), casSessionMappingStorage));
	}

	/**
	 * URL de déconnexion de l'ENT : {@code <server-url>/logout?service=<racine d'Evalio>}. La racine est déduite de
	 * {@code service-url} (même origine, chemin {@code /}) : le CAS n'y renvoie le navigateur que si le service est
	 * autorisé et si la redirection après déconnexion est activée côté serveur CAS ({@code followServiceRedirects}) ;
	 * sinon il affiche sa propre page « vous êtes déconnecté ». Pas {@code /login/cas} : sans ticket, ce retour
	 * finirait en échec de connexion.
	 */
	static String casLogoutUrl(EvalioProperties props) {
		String evalioRoot = URI.create(props.cas().serviceUrl()).resolve("/").toString();
		return serverUrl(props) + "/logout?service=" + URLEncoder.encode(evalioRoot, StandardCharsets.UTF_8);
	}

	/**
	 * Volontairement <strong>pas</strong> un {@code @Bean} : un bean {@code AuthenticationProvider} désactive
	 * l'utilisateur en mémoire de Spring Boot ({@code spring.security.user.*}) et deviendrait le provider global,
	 * ce qui casserait l'authentification HTTP Basic de la chaîne Actuator.
	 */
	static CasAuthenticationProvider casAuthenticationProvider(ServiceProperties serviceProperties,
			TicketValidator ticketValidator,
			AuthenticationUserDetailsService<CasAssertionAuthenticationToken> userDetailsService,
			EvalioProperties props) {
		CasAuthenticationProvider provider = new CasAuthenticationProvider();
		provider.setServiceProperties(serviceProperties);
		provider.setTicketValidator(ticketValidator);
		provider.setAuthenticationUserDetailsService(userDetailsService);
		// Signe le jeton CasAuthenticationToken conservé en session.
		provider.setKey(props.cas().key());
		provider.afterPropertiesSet();
		return provider;
	}

	private static String serverUrl(EvalioProperties props) {
		return StringUtils.trimTrailingCharacter(props.cas().serverUrl(), '/');
	}

	/**
	 * Borne l'appel de validation du ticket : sans délai, un CAS qui ne répond plus bloquerait indéfiniment un thread
	 * de Tomcat par tentative de connexion.
	 */
	record TimeoutURLConnectionFactory(Duration timeout, HttpURLConnectionFactory delegate)
			implements HttpURLConnectionFactory {

		@Override
		public HttpURLConnection buildHttpURLConnection(URLConnection connection) {
			int millis = Math.toIntExact(timeout.toMillis());
			connection.setConnectTimeout(millis);
			connection.setReadTimeout(millis);
			return delegate.buildHttpURLConnection(connection);
		}

	}

}
