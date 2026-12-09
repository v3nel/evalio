package fr.evalio.backend.common.error;

import java.io.IOException;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ProblemDetailAccessDeniedHandler implements AccessDeniedHandler {

	/** Même valeur que {@code SecurityConfig.ME_PATH} (pas d'import : {@code common} ne dépend pas de {@code config}). */
	static final String ME_PATH = "/api/me";

	private final JsonMapper jsonMapper;

	public ProblemDetailAccessDeniedHandler(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException) throws IOException {
		ErrorCode code = codeFor(request, accessDeniedException);
		// Toujours 403 ici, y compris pour STUDENT_NOT_FOUND (404 dans ErrorCode, pour une fiche introuvable) :
		// l'utilisateur est authentifié mais n'a pas le droit d'accéder à ses propres données faute d'étudiant lié.
		ProblemDetail problem = ProblemDetails.of(
				code,
				HttpStatus.FORBIDDEN,
				code.title(),
				code.defaultMessage(),
				ProblemDetails.instanceOf(request));
		ProblemDetails.write(response, problem, jsonMapper);
	}

	/**
	 * {@code STUDENT_NOT_FOUND} pour un utilisateur connecté sans étudiant lié qui appelle {@code /api/me/**} : le
	 * front peut alors afficher « compte non rattaché » au lieu d'un refus générique.
	 */
	private static ErrorCode codeFor(HttpServletRequest request, AccessDeniedException exception) {
		if (exception instanceof CsrfException) {
			return ErrorCode.CSRF;
		}
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof EvalioPrincipal principal
				&& !principal.hasStudent() && isMePath(request)) {
			return ErrorCode.STUDENT_NOT_FOUND;
		}
		return ErrorCode.FORBIDDEN;
	}

	private static boolean isMePath(HttpServletRequest request) {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		return path.equals(ME_PATH) || path.startsWith(ME_PATH + "/");
	}

}
