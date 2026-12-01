package fr.evalio.backend.common.error;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityProblemDetailHandlersTest {

	private final JsonMapper jsonMapper = JsonMapper.builder()
		.addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
		.build();

	private final ProblemDetailAuthenticationEntryPoint entryPoint = new ProblemDetailAuthenticationEntryPoint(
			jsonMapper);
	private final ProblemDetailAccessDeniedHandler accessDeniedHandler = new ProblemDetailAccessDeniedHandler(
			jsonMapper);

	@Test
	void entryPointWrites401UnauthenticatedProblemDetail() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
		MockHttpServletResponse response = new MockHttpServletResponse();

		entryPoint.commence(request, response, new InsufficientAuthenticationException("Full authentication required"));

		assertThat(response.getStatus()).isEqualTo(401);
		assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

		JsonNode body = jsonMapper.readTree(response.getContentAsByteArray());
		assertThat(body.get("type").asString()).isEqualTo("urn:evalio:error:unauthenticated");
		assertThat(body.get("title").asString()).isEqualTo("Authentification requise");
		assertThat(body.get("status").asInt()).isEqualTo(401);
		assertThat(body.get("detail").asString()).isEqualTo("Authentification requise.");
		assertThat(body.get("instance").asString()).isEqualTo("/api/me");
		assertThat(body.get("code").asString()).isEqualTo("UNAUTHENTICATED");
		assertThat(body.get("message").asString()).isEqualTo("Authentification requise.");
	}

	@Test
	void accessDeniedHandlerWrites403ForbiddenProblemDetail() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/sync");
		MockHttpServletResponse response = new MockHttpServletResponse();

		accessDeniedHandler.handle(request, response, new AccessDeniedException("Access Denied"));

		assertThat(response.getStatus()).isEqualTo(403);
		assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

		JsonNode body = jsonMapper.readTree(response.getContentAsByteArray());
		assertThat(body.get("type").asString()).isEqualTo("urn:evalio:error:forbidden");
		assertThat(body.get("title").asString()).isEqualTo("Accès refusé");
		assertThat(body.get("status").asInt()).isEqualTo(403);
		assertThat(body.get("instance").asString()).isEqualTo("/api/admin/sync");
		assertThat(body.get("code").asString()).isEqualTo("FORBIDDEN");
		assertThat(body.get("message").asString())
			.isEqualTo("Vous n'avez pas les droits nécessaires pour effectuer cette action.");
	}

	@Test
	void accessDeniedHandlerMapsMissingAndInvalidCsrfExceptionsToCsrfCode() throws Exception {
		MockHttpServletRequest missingRequest = new MockHttpServletRequest("POST", "/api/evaluations");
		MockHttpServletResponse missingResponse = new MockHttpServletResponse();
		accessDeniedHandler.handle(missingRequest, missingResponse, new MissingCsrfTokenException("token"));

		assertThat(missingResponse.getStatus()).isEqualTo(403);
		assertThat(missingResponse.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		JsonNode missingBody = jsonMapper.readTree(missingResponse.getContentAsByteArray());
		assertThat(missingBody.get("code").asString()).isEqualTo("CSRF");
		assertThat(missingBody.get("type").asString()).isEqualTo("urn:evalio:error:csrf");
		assertThat(missingBody.get("message").asString()).isEqualTo("Jeton de sécurité CSRF manquant ou invalide.");

		MockHttpServletRequest invalidRequest = new MockHttpServletRequest("POST", "/api/evaluations");
		MockHttpServletResponse invalidResponse = new MockHttpServletResponse();
		DefaultCsrfToken expectedToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "expected");
		accessDeniedHandler.handle(invalidRequest, invalidResponse, new InvalidCsrfTokenException(expectedToken, "bad"));

		assertThat(invalidResponse.getStatus()).isEqualTo(403);
		JsonNode invalidBody = jsonMapper.readTree(invalidResponse.getContentAsByteArray());
		assertThat(invalidBody.get("code").asString()).isEqualTo("CSRF");
	}

}
