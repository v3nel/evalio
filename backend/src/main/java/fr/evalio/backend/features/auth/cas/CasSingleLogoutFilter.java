package fr.evalio.backend.features.auth.cas;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apereo.cas.client.session.SessionMappingStorage;
import org.apereo.cas.client.session.SingleSignOutHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Single Logout CAS : quand l'étudiant se déconnecte de l'ENT, le serveur CAS envoie (de serveur à serveur) un
 * {@code POST <service-url>} avec un paramètre {@code logoutRequest} contenant le ticket ; la session Evalio ouverte
 * avec ce ticket est alors invalidée.
 *
 * <p>
 * Équivalent du {@code SingleSignOutFilter} du client CAS, mais :
 * <ul>
 * <li>limité à l'URL de service ({@code /login/cas}), alors que le filtre d'origine traite tout {@code ?ticket=} ou
 * {@code logoutRequest} reçu sur n'importe quelle route ;</li>
 * <li>sans état statique : le {@code SingleSignOutFilter} partage un handler {@code static} pour toute la JVM.</li>
 * </ul>
 * Placé avant le {@code CsrfFilter} : la requête de déconnexion du CAS n'a pas de jeton CSRF, et elle est traitée
 * (puis la chaîne arrêtée) avant ce contrôle.
 */
public class CasSingleLogoutFilter extends OncePerRequestFilter {

	private final RequestMatcher callbackMatcher;

	private final SingleSignOutHandler handler = new SingleSignOutHandler();

	public CasSingleLogoutFilter(String callbackPath, SessionMappingStorage sessionMappingStorage) {
		this.callbackMatcher = PathPatternRequestMatcher.pathPattern(callbackPath);
		handler.setSessionMappingStorage(sessionMappingStorage);
		handler.init();
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !callbackMatcher.matches(request);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		// process() enregistre ticket → session sur le retour du CAS, et invalide la session sur une requête de
		// déconnexion (il renvoie alors false : la réponse est un 200 vide, la chaîne s'arrête là).
		if (handler.process(request, response)) {
			chain.doFilter(request, response);
		}
	}

}
