package fr.evalio.backend.features.auth.cas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;

/**
 * Partie CAS de la déconnexion locale ({@code POST /api/auth/logout}), ajoutée au {@code LogoutFilter} par
 * {@link CasLoginConfigurer} :
 * <ul>
 * <li>oublie le ticket CAS de la session dans le {@link CasSessionMappingStorage}, avant que la session soit
 * invalidée (le {@code HttpSessionListener} du stockage le ferait aussi à la destruction : ceinture et bretelles) ;
 * </li>
 * <li>écrit l'URL de déconnexion de l'ENT ({@code <server-url>/logout?service=...}) dans l'en-tête
 * {@value #LOGOUT_URL_HEADER} de la réponse 204, pour que le front y envoie le navigateur s'il veut aussi fermer la
 * session ENT (SSO). Toujours présent, même sans session Evalio : la session ENT peut survivre à celle d'Evalio.</li>
 * </ul>
 * En-tête plutôt que corps JSON : la réponse reste un 204 sans corps, quel que soit {@code evalio.cas.enabled}.
 */
public final class CasLogoutHandler implements LogoutHandler {

	public static final String LOGOUT_URL_HEADER = "X-Cas-Logout-Url";

	private final String casLogoutUrl;

	private final CasSessionMappingStorage sessionMappingStorage;

	CasLogoutHandler(String casLogoutUrl, CasSessionMappingStorage sessionMappingStorage) {
		this.casLogoutUrl = casLogoutUrl;
		this.sessionMappingStorage = sessionMappingStorage;
	}

	@Override
	public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			sessionMappingStorage.forget(session);
		}
		response.setHeader(LOGOUT_URL_HEADER, casLogoutUrl);
	}

	String casLogoutUrl() {
		return casLogoutUrl;
	}

}
