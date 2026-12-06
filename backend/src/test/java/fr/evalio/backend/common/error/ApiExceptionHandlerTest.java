package fr.evalio.backend.common.error;

import java.net.URI;
import java.util.Set;

import fr.evalio.backend.config.TimeConfig;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ApiExceptionHandlerTest.ErrorTestController.class)
@Import({
		ApiExceptionHandler.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class,
		ApiExceptionHandlerTest.ErrorTestController.class,
		ApiExceptionHandlerTest.TestSecurityConfig.class
})
@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	@WithMockUser
	void notFoundExceptionReturns404ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/test/not-found"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:not-found"))
			.andExpect(jsonPath("$.title").value("Ressource introuvable"))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Évaluation introuvable"))
			.andExpect(jsonPath("$.instance").value("/api/test/not-found"))
			.andExpect(jsonPath("$.code").value("NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("Évaluation introuvable"));
	}

	@Test
	@WithMockUser
	void studentNotFoundReturns404WithStudentNotFoundCode() throws Exception {
		mockMvc.perform(get("/api/test/student-not-found"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:student-not-found"))
			.andExpect(jsonPath("$.title").value("Étudiant introuvable"))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("Aucun étudiant avec cet identifiant"));
	}

	@Test
	@WithMockUser
	void conflictExceptionReturns409ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/test/conflict"))
			.andExpect(status().isConflict())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:conflict"))
			.andExpect(jsonPath("$.title").value("Conflit"))
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("Cette ressource existe déjà"));
	}

	@Test
	@WithMockUser
	void syncRunningConflictReturns409WithSyncRunningCode() throws Exception {
		mockMvc.perform(get("/api/test/sync-running"))
			.andExpect(status().isConflict())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("SYNC_RUNNING"))
			.andExpect(jsonPath("$.message").value("Une synchronisation ScoDoc est déjà en cours"));
	}

	@Test
	@WithMockUser
	void customApiExceptionSupportsRateLimitedAndInvalidRedirect() throws Exception {
		mockMvc.perform(get("/api/test/invalid-redirect"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("INVALID_REDIRECT"))
			.andExpect(jsonPath("$.message").value("URL de redirection non autorisée"));

		mockMvc.perform(get("/api/test/rate-limited"))
			.andExpect(status().isTooManyRequests())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(429))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"))
			.andExpect(jsonPath("$.message").value("Trop de tentatives, réessayez plus tard"));
	}

	@Test
	@WithMockUser
	void errorResponseExceptionIsNormalizedToProblemDetail() throws Exception {
		mockMvc.perform(get("/api/test/error-response-400"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("INVALID_REDIRECT"))
			.andExpect(jsonPath("$.message").value("Redirection refusée"))
			.andExpect(jsonPath("$.instance").value("/api/test/error-response-400"));

		MvcResult result = mockMvc.perform(get("/api/test/error-response-500"))
			.andExpect(status().isInternalServerError())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(500))
			.andExpect(jsonPath("$.code").value("INTERNAL"))
			.andExpect(jsonPath("$.message").value("Erreur interne"))
			.andReturn();

		assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-upstream-token");
	}

	@Test
	@WithMockUser
	void requestBodyValidationReturns400WithFieldErrors() throws Exception {
		mockMvc.perform(post("/api/test/validate-body")
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "", "code": "invalid!"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:validation"))
			.andExpect(jsonPath("$.title").value("Données invalides"))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("La requête contient des données invalides."))
			.andExpect(jsonPath("$.instance").value("/api/test/validate-body"))
			.andExpect(jsonPath("$.errors", hasSize(2)))
			.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "code")));
	}

	@Test
	@WithMockUser
	void requestParamValidationReturns400WithFieldErrors() throws Exception {
		mockMvc.perform(get("/api/test/validate-param")
			.param("q", "   ")
			.param("page", "0"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors", hasSize(2)))
			.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("q", "page")));
	}

	@Test
	@WithMockUser
	void constraintViolationExceptionReturns400WithFieldErrors() throws Exception {
		mockMvc.perform(get("/api/test/constraint-violation"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors", hasSize(2)))
			.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "code")));
	}

	@Test
	@WithMockUser
	void malformedJsonReturns400WithoutLeakingJacksonInternals() throws Exception {
		MvcResult result = mockMvc.perform(post("/api/test/validate-body")
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{ invalid json"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("Corps de requête invalide ou illisible."))
			.andReturn();

		String body = result.getResponse().getContentAsString();
		assertThat(body).doesNotContain("jackson", "JsonParseException", "StreamReadException");
	}

	@Test
	@WithMockUser
	void missingRequestParamReturns400WithFieldError() throws Exception {
		mockMvc.perform(get("/api/test/required-param"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0].field").value("semesterId"));
	}

	@Test
	@WithMockUser
	void typeMismatchReturns400WithoutLeakingJavaTypes() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/test/typed-param").param("limit", "abc"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors[0].field").value("limit"))
			.andReturn();

		assertThat(result.getResponse().getContentAsString()).doesNotContain("java.lang.Integer", "NumberFormatException");
	}

	@Test
	@WithMockUser
	void unsupportedMethodReturns405WithAllowHeader() throws Exception {
		mockMvc.perform(delete("/api/test/not-found").with(csrf()))
			.andExpect(status().isMethodNotAllowed())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(header().exists("Allow"))
			.andExpect(jsonPath("$.status").value(405))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.title").value("Méthode non autorisée"))
			.andExpect(jsonPath("$.message").value("Méthode HTTP non autorisée pour cette ressource."));
	}

	@Test
	@WithMockUser
	void unknownRouteReturns404ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/test/does-not-exist"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.code").value("NOT_FOUND"))
			.andExpect(jsonPath("$.title").value("Ressource introuvable"))
			.andExpect(jsonPath("$.message").value("La ressource demandée est introuvable."));
	}

	@Test
	@WithMockUser
	void unexpectedRuntimeExceptionReturnsGeneric500AndLogsStacktraceWithRequestId(CapturedOutput output)
			throws Exception {
		MvcResult result = mockMvc.perform(get("/api/test/runtime-error")
			.header("X-Request-Id", "req-test-42"))
			.andExpect(status().isInternalServerError())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:internal"))
			.andExpect(jsonPath("$.title").value("Erreur interne"))
			.andExpect(jsonPath("$.status").value(500))
			.andExpect(jsonPath("$.detail").value("Erreur interne"))
			.andExpect(jsonPath("$.instance").value("/api/test/runtime-error"))
			.andExpect(jsonPath("$.code").value("INTERNAL"))
			.andExpect(jsonPath("$.message").value("Erreur interne"))
			.andReturn();

		String body = result.getResponse().getContentAsString();
		assertThat(body).doesNotContain(
				"PSQLException",
				"SELECT * FROM students",
				"RuntimeException",
				"stackTrace",
				"trace",
				"fr.evalio");

		assertThat(output.getOut())
			.contains("req-test-42")
			.contains("PSQLException: SELECT * FROM students");
	}

	@Test
	@WithMockUser
	void accessDeniedExceptionInControllerIsNotSwallowedAs500() throws Exception {
		mockMvc.perform(get("/api/test/access-denied"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.title").value("Accès refusé"))
			.andExpect(jsonPath("$.message").value("Vous n'avez pas les droits nécessaires pour effectuer cette action."))
			.andExpect(jsonPath("$.instance").value("/api/test/access-denied"));
	}

	@Test
	void unauthenticatedRequestReturns401ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/test/not-found"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:unauthenticated"))
			.andExpect(jsonPath("$.title").value("Authentification requise"))
			.andExpect(jsonPath("$.status").value(401))
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
			.andExpect(jsonPath("$.message").value("Authentification requise."))
			.andExpect(jsonPath("$.instance").value("/api/test/not-found"));
	}

	@Test
	@WithMockUser
	void missingCsrfTokenReturns403WithCsrfCode() throws Exception {
		mockMvc.perform(post("/api/test/validate-body")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "Algorithmique", "code": "R101"}
					"""))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("urn:evalio:error:csrf"))
			.andExpect(jsonPath("$.title").value("Jeton CSRF invalide"))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.code").value("CSRF"))
			.andExpect(jsonPath("$.message").value("Jeton de sécurité CSRF manquant ou invalide."))
			.andExpect(jsonPath("$.instance").value("/api/test/validate-body"));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestSecurityConfig {

		@Bean
		SecurityFilterChain testSecurityFilterChain(
				HttpSecurity http,
				ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
				ProblemDetailAccessDeniedHandler accessDeniedHandler) throws Exception {
			return http
				.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
				.exceptionHandling(ex -> ex
					.authenticationEntryPoint(authenticationEntryPoint)
					.accessDeniedHandler(accessDeniedHandler))
				.build();
		}

	}

	@RestController
	@RequestMapping("/api/test")
	@Validated
	static class ErrorTestController {

		private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

		@GetMapping("/not-found")
		void notFound() {
			throw new NotFoundException("Évaluation introuvable");
		}

		@GetMapping("/student-not-found")
		void studentNotFound() {
			throw NotFoundException.student("Aucun étudiant avec cet identifiant");
		}

		@GetMapping("/conflict")
		void conflict() {
			throw new ConflictException("Cette ressource existe déjà");
		}

		@GetMapping("/sync-running")
		void syncRunning() {
			throw ConflictException.syncRunning("Une synchronisation ScoDoc est déjà en cours");
		}

		@GetMapping("/invalid-redirect")
		void invalidRedirect() {
			throw new ApiException(ErrorCode.INVALID_REDIRECT, "URL de redirection non autorisée");
		}

		@GetMapping("/rate-limited")
		void rateLimited() {
			throw new ApiException(ErrorCode.RATE_LIMITED, "Trop de tentatives, réessayez plus tard");
		}

		@GetMapping("/error-response-400")
		void errorResponse400() {
			ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Redirection refusée");
			detail.setType(URI.create("urn:evalio:error:invalid-redirect"));
			detail.setProperty("code", ErrorCode.INVALID_REDIRECT.name());
			throw new ErrorResponseException(HttpStatus.BAD_REQUEST, detail, null);
		}

		@GetMapping("/error-response-500")
		void errorResponse500() {
			ProblemDetail detail = ProblemDetail.forStatusAndDetail(
					HttpStatus.INTERNAL_SERVER_ERROR,
					"Upstream failed with secret-upstream-token");
			throw new ErrorResponseException(HttpStatus.INTERNAL_SERVER_ERROR, detail, null);
		}

		@PostMapping("/validate-body")
		String validateBody(@Valid @RequestBody SampleInput input) {
			return input.name();
		}

		@GetMapping("/validate-param")
		String validateParam(
				@RequestParam @NotBlank(message = "La recherche est obligatoire") String q,
				@RequestParam @Min(value = 1, message = "La page doit être >= 1") int page) {
			return q + ":" + page;
		}

		@GetMapping("/constraint-violation")
		void constraintViolation() {
			Set<ConstraintViolation<SampleInput>> violations = VALIDATOR.validate(new SampleInput("", "bad!"));
			throw new ConstraintViolationException(violations);
		}

		@GetMapping("/required-param")
		String requiredParam(@RequestParam String semesterId) {
			return semesterId;
		}

		@GetMapping("/typed-param")
		int typedParam(@RequestParam int limit) {
			return limit;
		}

		@GetMapping("/runtime-error")
		void runtimeError() {
			throw new RuntimeException("PSQLException: SELECT * FROM students failed");
		}

		@GetMapping("/access-denied")
		void accessDenied() {
			throw new AccessDeniedException("Refus métier dans le contrôleur");
		}

	}

	record SampleInput(
			@NotBlank(message = "Le nom est obligatoire") @Size(max = 100) String name,
			@NotBlank @Pattern(regexp = "^[A-Z0-9]+$", message = "Le code doit être alphanumérique en majuscules") String code) {
	}

}
