package fr.evalio.backend.features.auth.cas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.security.cas.web.CasAuthenticationEntryPoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Point d'entrée de la connexion ENT : le front navigue (pas de {@code fetch}) vers
 * {@code GET /api/auth/cas/login?redirect=/ue/123}, Evalio mémorise {@code redirect} en session puis renvoie le
 * navigateur vers la page de connexion du CAS avec {@code service=<evalio.cas.service-url>}.
 *
 * <p>
 * Le retour du CAS ({@code GET /login/cas?ticket=ST-...}) est traité par le {@code CasAuthenticationFilter} (voir
 * {@link CasLoginConfigurer}), puis {@link CasLoginSuccessHandler} renvoie vers la page mémorisée.
 */
@RestController
@ConditionalOnBooleanProperty(CasSecurityConfig.ENABLED_PROPERTY)
public class CasLoginController {

	public static final String LOGIN_PATH = "/api/auth/cas/login";

	public static final String REDIRECT_SESSION_KEY = "evalio.redirect";

	private final CasAuthenticationEntryPoint entryPoint;

	public CasLoginController(CasAuthenticationEntryPoint entryPoint) {
		this.entryPoint = entryPoint;
	}

	@GetMapping(LOGIN_PATH)
	public void login(@RequestParam(required = false) String redirect,
			HttpServletRequest request, HttpServletResponse response) throws Exception {
		String safe = RedirectValidator.validate(redirect);
		request.getSession().setAttribute(REDIRECT_SESSION_KEY, safe);
		// 302 vers <server-url>/login?service=<service-url encodée>
		entryPoint.commence(request, response, null);
	}

}
