package fr.evalio.backend.common.error;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fabrique centralisée de réponses RFC 9457 ({@link ProblemDetail}) pour garantir un format
 * homogène entre {@link ApiExceptionHandler} et les handlers Spring Security (401/403/CSRF).
 */
public final class ProblemDetails {

	public static final String CODE_PROPERTY = "code";
	public static final String MESSAGE_PROPERTY = "message";
	public static final String ERRORS_PROPERTY = "errors";

	private ProblemDetails() {
	}

	public static ProblemDetail of(ErrorCode code, @Nullable String message, @Nullable URI instance) {
		return of(code, code.status(), code.title(), message, instance);
	}

	public static ProblemDetail of(
			ErrorCode code,
			HttpStatusCode status,
			@Nullable String title,
			@Nullable String message,
			@Nullable URI instance) {
		String safeMessage = (message == null || message.isBlank()) ? code.defaultMessage() : message;
		String safeTitle = (title == null || title.isBlank()) ? code.title() : title;
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, safeMessage);
		problem.setType(code.typeUri());
		problem.setTitle(safeTitle);
		if (instance != null) {
			problem.setInstance(instance);
		}
		problem.setProperty(CODE_PROPERTY, code.name());
		problem.setProperty(MESSAGE_PROPERTY, safeMessage);
		return problem;
	}

	public static ProblemDetail validation(
			@Nullable String message,
			List<FieldValidationError> errors,
			@Nullable URI instance) {
		ProblemDetail problem = of(ErrorCode.VALIDATION, HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION.title(), message,
				instance);
		problem.setProperty(ERRORS_PROPERTY, List.copyOf(errors));
		return problem;
	}

	public static @Nullable URI instanceOf(@Nullable HttpServletRequest request) {
		if (request == null) {
			return null;
		}
		String requestUri = request.getRequestURI();
		if (requestUri == null || requestUri.isBlank()) {
			return null;
		}
		try {
			return URI.create(requestUri);
		}
		catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	public static @Nullable URI instanceOf(@Nullable WebRequest request) {
		if (request instanceof ServletWebRequest servletWebRequest) {
			return instanceOf(servletWebRequest.getRequest());
		}
		return null;
	}

	public static ErrorCode defaultCodeFor(HttpStatusCode status) {
		int value = status.value();
		if (value == HttpStatus.UNAUTHORIZED.value()) {
			return ErrorCode.UNAUTHENTICATED;
		}
		if (value == HttpStatus.FORBIDDEN.value()) {
			return ErrorCode.FORBIDDEN;
		}
		if (value == HttpStatus.NOT_FOUND.value()) {
			return ErrorCode.NOT_FOUND;
		}
		if (value == HttpStatus.CONFLICT.value()) {
			return ErrorCode.CONFLICT;
		}
		if (value == HttpStatus.TOO_MANY_REQUESTS.value()) {
			return ErrorCode.RATE_LIMITED;
		}
		if (status.is5xxServerError()) {
			return ErrorCode.INTERNAL;
		}
		return ErrorCode.VALIDATION;
	}

	static void write(HttpServletResponse response, ProblemDetail problem, JsonMapper jsonMapper) throws IOException {
		response.setStatus(problem.getStatus());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		jsonMapper.writeValue(response.getOutputStream(), problem);
	}

}
