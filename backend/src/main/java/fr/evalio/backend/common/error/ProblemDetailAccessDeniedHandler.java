package fr.evalio.backend.common.error;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ProblemDetailAccessDeniedHandler implements AccessDeniedHandler {

	private final JsonMapper jsonMapper;

	public ProblemDetailAccessDeniedHandler(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException) throws IOException {
		ErrorCode code = (accessDeniedException instanceof CsrfException) ? ErrorCode.CSRF : ErrorCode.FORBIDDEN;
		ProblemDetail problem = ProblemDetails.of(
				code,
				code.defaultMessage(),
				ProblemDetails.instanceOf(request));
		ProblemDetails.write(response, problem, jsonMapper);
	}

}
