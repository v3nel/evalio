package fr.evalio.backend.features.auth.cas;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Authentification")
@ConditionalOnBooleanProperty(CasSecurityConfig.ENABLED_PROPERTY)
public class CasLoginController {

	public static final String LOGIN_PATH = "/api/auth/cas/login";

	public static final String REDIRECT_SESSION_KEY = "evalio.redirect";

	private final CasAuthenticationEntryPoint entryPoint;

	public CasLoginController(CasAuthenticationEntryPoint entryPoint) {
		this.entryPoint = entryPoint;
	}

	@GetMapping(LOGIN_PATH)
	@Operation(operationId = "loginWithCas", summary = "Se connecter avec le CAS de l'ENT",
			description = "À ouvrir par navigation (pas par `fetch`). Mémorise `redirect` (chemin interne, `/` par défaut) puis redirige vers le CAS ; le retour sur `/login/cas` ouvre la session.")
	@SecurityRequirements
	@ApiResponse(responseCode = "302", description = "Redirection vers la page de connexion du CAS.")
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	public void login(@RequestParam(required = false) String redirect,
			HttpServletRequest request, HttpServletResponse response) throws Exception {
		String safe = RedirectValidator.validate(redirect);
		request.getSession().setAttribute(REDIRECT_SESSION_KEY, safe);
		// 302 vers <server-url>/login?service=<service-url encodée>
		entryPoint.commence(request, response, null);
	}

}
