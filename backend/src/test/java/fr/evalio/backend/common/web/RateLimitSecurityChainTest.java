package fr.evalio.backend.common.web;

import java.util.UUID;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le filtre dans la vraie chaîne de {@link SecurityConfig} : placé après l'authentification, il connaît l'utilisateur
 * et couvre aussi la route publique de login. Limites explicites (celles de l'énoncé), le profil {@code test} les
 * relevant autrement.
 */
@WebMvcTest(controllers = RateLimitSecurityChainTest.StubController.class, properties = {
		"evalio.rate-limit.limits.cas-login.capacity=20",
		"evalio.rate-limit.limits.cas-login.period=1m",
		"evalio.rate-limit.limits.export.capacity=3",
		"evalio.rate-limit.limits.export.period=1h",
		"evalio.rate-limit.limits.default.capacity=300",
		"evalio.rate-limit.limits.default.period=1m"
})
@Import({
		SecurityConfig.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class,
		RateLimitSecurityChainTest.StubController.class
})
@ActiveProfiles("test")
class RateLimitSecurityChainTest {

	@Autowired
	private MockMvc mockMvc;

	private static RequestPostProcessor asUser(UUID userId) {
		EvalioPrincipal principal = EvalioPrincipal.of(userId, UUID.randomUUID(), "abcd1234", false);
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities()));
	}

	@Test
	void fourthExportInTheHourGives429WithRetryAfter() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/me/export").with(asUser(user)))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		// Un autre utilisateur n'est pas touché.
		mockMvc.perform(get("/api/me/export").with(asUser(UUID.randomUUID()))).andExpect(status().isOk());
	}

	@Test
	void publicCasLoginRouteIsLimitedPerIp() throws Exception {
		for (int i = 0; i < 20; i++) {
			mockMvc.perform(get("/api/auth/cas/login").with(from("203.0.113.50"))).andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/auth/cas/login").with(from("203.0.113.50")))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		mockMvc.perform(get("/api/auth/cas/login").with(from("203.0.113.51"))).andExpect(status().isOk());
	}

	@Test
	void requestsRefusedByAuthorizationAreNotCounted() throws Exception {
		// Placé après l'AuthorizationFilter : un anonyme sur une route protégée reste un 401, jamais un 429.
		for (int i = 0; i < 10; i++) {
			mockMvc.perform(get("/api/me/export")).andExpect(status().isUnauthorized());
		}
	}

	private static RequestPostProcessor from(String ip) {
		return request -> {
			request.setRemoteAddr(ip);
			return request;
		};
	}

	@RestController
	static class StubController {

		@GetMapping({ "/api/me/export", "/api/auth/cas/login" })
		String ok() {
			return "ok";
		}

	}

}
