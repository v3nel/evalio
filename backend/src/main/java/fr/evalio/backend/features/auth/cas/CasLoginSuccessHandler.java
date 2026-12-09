package fr.evalio.backend.features.auth.cas;

import java.io.IOException;

import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * Après validation du ticket : 302 vers la page mémorisée par {@link CasLoginController} (défaut {@code /}).
 *
 * <p>
 * Quand ce handler est appelé, l'identifiant de session a déjà changé (stratégie {@code changeSessionId()} de la
 * chaîne, appliquée par le filtre CAS) ; les attributs, dont {@link CasLoginController#REDIRECT_SESSION_KEY}, sont
 * conservés.
 */
public class CasLoginSuccessHandler implements AuthenticationSuccessHandler {

	private static final Logger log = LoggerFactory.getLogger(CasLoginSuccessHandler.class);

	private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		String target = RedirectValidator.DEFAULT_REDIRECT;
		HttpSession session = request.getSession(false);
		if (session != null) {
			if (session.getAttribute(CasLoginController.REDIRECT_SESSION_KEY) instanceof String saved) {
				target = saved;
			}
			session.removeAttribute(CasLoginController.REDIRECT_SESSION_KEY);
			session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
		}
		// Jamais le ticket ni le cas_uid en clair.
		String casUidHash = (authentication.getPrincipal() instanceof EvalioPrincipal principal)
				? principal.casUidHash() : LogHashes.shortSha256(authentication.getName());
		log.info("Connexion CAS réussie casUidHash={}", casUidHash);
		redirectStrategy.sendRedirect(request, response, target);
	}

}
