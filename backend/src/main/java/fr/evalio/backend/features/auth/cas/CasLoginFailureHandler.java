package fr.evalio.backend.features.auth.cas;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;

/**
 * Ticket refusé (invalide, expiré, déjà utilisé, CAS injoignable) : 302 vers la page de connexion du front avec
 * {@code ?error=cas}.
 *
 * <p>
 * Seul le type de l'exception est journalisé : le message d'une {@code TicketValidationException} reprend souvent la
 * réponse du CAS, qui contient le ticket.
 */
public class CasLoginFailureHandler extends SimpleUrlAuthenticationFailureHandler {

	public static final String FAILURE_URL = "/connexion?error=cas";

	private static final Logger log = LoggerFactory.getLogger(CasLoginFailureHandler.class);

	public CasLoginFailureHandler() {
		super(FAILURE_URL);
		// Ne pas créer de session (ni y stocker l'exception) pour une tentative refusée.
		setAllowSessionCreation(false);
	}

	@Override
	public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException exception) throws IOException, ServletException {
		Throwable cause = (exception.getCause() != null) ? exception.getCause() : exception;
		log.info("Échec de connexion CAS ({})", cause.getClass().getSimpleName());
		super.onAuthenticationFailure(request, response, exception);
	}

}
