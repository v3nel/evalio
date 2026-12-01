package fr.evalio.backend.common.error;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Point d'entrée Spring Security pour les requêtes non authentifiées (HTTP 401).
 * Produit une réponse RFC 9457 identique à {@link ApiExceptionHandler} afin d'être
 * branché dans {@code SecurityConfig} (issue 13).
 */
@Component
public class ProblemDetailAuthenticationEntryPoint implements AuthenticationEntryPoint {

	private final JsonMapper jsonMapper;

	public ProblemDetailAuthenticationEntryPoint(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	@Override
	public void commence(
			HttpServletRequest request,
			HttpServletResponse response,
			AuthenticationException authException) throws IOException {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.UNAUTHENTICATED,
				ErrorCode.UNAUTHENTICATED.defaultMessage(),
				ProblemDetails.instanceOf(request));
		ProblemDetails.write(response, problem, jsonMapper);
	}

}
