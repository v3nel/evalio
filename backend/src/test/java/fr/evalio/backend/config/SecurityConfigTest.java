package fr.evalio.backend.config;

import java.security.Principal;
import java.util.UUID;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.features.auth.CsrfController;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = { SecurityConfigTest.SecuredTestController.class, CsrfController.class })
@Import({
		SecurityConfig.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class,
		SecurityConfigTest.SecuredTestController.class
})
@ActiveProfiles("test")
class SecurityConfigTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void anonymousGets401Json() throws Exception {
		mockMvc.perform(get("/api/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().doesNotExist("Location"))
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(401))
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
			.andExpect(jsonPath("$.instance").value("/api/me"));
	}

	@Test
	void anonymousDoesNotGetASession() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/me"))
			.andExpect(status().isUnauthorized())
			.andReturn();

		assertThat(result.getRequest().getSession(false)).isNull();
	}

	@Test
	void studentCanReadApi() throws Exception {
		mockMvc.perform(get("/api/me").with(user("alice").roles("STUDENT")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("alice"));
	}

	@Test
	void studentGets403OnAdmin() throws Exception {
		mockMvc.perform(get("/api/admin/x").with(user("a").roles("STUDENT")))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void anonymousGets401OnAdmin() throws Exception {
		mockMvc.perform(get("/api/admin/x"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void adminCanReachAdminRoutes() throws Exception {
		mockMvc.perform(get("/api/admin/x").with(user("root").roles("ADMIN")))
			.andExpect(status().isOk());
	}

	@Test
	void routesOutsideApiAreDeniedByDefault() throws Exception {
		mockMvc.perform(get("/not-api").with(user("a").roles("ADMIN")))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void devLoginIsNotPermittedOutsideDevProfile() throws Exception {
		mockMvc.perform(get("/api/dev/login").param("as", "x"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void postWithoutCsrfGives403Csrf() throws Exception {
		mockMvc.perform(post("/api/me/actions").with(user("a").roles("STUDENT")))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("CSRF"));
	}

	@Test
	void patchWithoutCsrfGives403Csrf() throws Exception {
		mockMvc.perform(patch("/api/me/settings")
			.with(user("a").roles("STUDENT"))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CSRF"));
	}

	@Test
	void postWithCsrfPasses() throws Exception {
		mockMvc.perform(post("/api/me/actions").with(user("a").roles("STUDENT")).with(csrf()))
			.andExpect(status().isOk());
	}

	@Test
	void csrfEndpointIsPublicAndIssuesReadableXsrfCookie() throws Exception {
		mockMvc.perform(get("/api/auth/csrf"))
			.andExpect(status().isNoContent())
			.andExpect(cookie().exists("XSRF-TOKEN"))
			.andExpect(cookie().httpOnly("XSRF-TOKEN", false));
	}

	@Test
	void xsrfCookieCopiedIntoHeaderPassesCsrfCheck() throws Exception {
		Cookie xsrf = mockMvc.perform(get("/api/auth/csrf"))
			.andExpect(status().isNoContent())
			.andReturn()
			.getResponse()
			.getCookie("XSRF-TOKEN");
		assertThat(xsrf).isNotNull();

		mockMvc.perform(post("/api/me/actions")
			.with(user("a").roles("STUDENT"))
			.cookie(xsrf)
			.header("X-XSRF-TOKEN", xsrf.getValue()))
			.andExpect(status().isOk());

		mockMvc.perform(post("/api/me/actions")
			.with(user("a").roles("STUDENT"))
			.cookie(xsrf)
			.header("X-XSRF-TOKEN", "forged"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CSRF"));
	}

	@Test
	void securityHeadersArePresent() throws Exception {
		mockMvc.perform(get("/api/me").secure(true))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("X-Frame-Options", "DENY"))
			.andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
			.andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
			.andExpect(header().string("Permissions-Policy", "geolocation=(), camera=(), microphone=()"))
			.andExpect(header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));
	}

	@Test
	void noCorsHeadersOutsideDevProfile() throws Exception {
		mockMvc.perform(get("/api/me")
			.with(user("a").roles("STUDENT"))
			.header("Origin", "http://evil.example"))
			.andExpect(header().doesNotExist("Access-Control-Allow-Origin"))
			.andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
	}

	@Test
	void principalLinkedToAStudentReachesMe() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", false);

		mockMvc.perform(get("/api/me").with(authentication(asToken(principal))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value(principal.userId().toString()));
	}

	@Test
	void principalWithoutStudentGets403StudentNotFoundOnMe() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false);

		mockMvc.perform(get("/api/me").with(authentication(asToken(principal))))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		mockMvc.perform(post("/api/me/actions").with(authentication(asToken(principal))).with(csrf()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	@Test
	void principalWithoutStudentCanStillReadFeatureFlags() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false);

		mockMvc.perform(get("/api/me/features").with(authentication(asToken(principal))))
			.andExpect(status().isOk());
	}

	@Test
	void anonymousGets401OnFeatureFlags() throws Exception {
		mockMvc.perform(get("/api/me/features"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void adminWithoutStudentReachesAdminButNotMe() throws Exception {
		EvalioPrincipal admin = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", true);

		mockMvc.perform(get("/api/admin/x").with(authentication(asToken(admin))))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/me").with(authentication(asToken(admin))))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	@Test
	void adminLinkedToAStudentReachesBoth() throws Exception {
		EvalioPrincipal admin = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", true);

		mockMvc.perform(get("/api/admin/x").with(authentication(asToken(admin)))).andExpect(status().isOk());
		mockMvc.perform(get("/api/me").with(authentication(asToken(admin)))).andExpect(status().isOk());
	}

	@Test
	void principalWithoutStudentGetsPlainForbiddenOnAdmin() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false);

		mockMvc.perform(get("/api/admin/x").with(authentication(asToken(principal))))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void otherPrincipalWithoutStudentRoleGetsPlainForbiddenOnMe() throws Exception {
		mockMvc.perform(get("/api/me").with(user("a").roles()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	private static UsernamePasswordAuthenticationToken asToken(EvalioPrincipal principal) {
		return UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
	}

	@RestController
	static class SecuredTestController {

		@GetMapping("/api/me")
		Me me(Principal principal) {
			return new Me(principal.getName());
		}

		@GetMapping("/api/me/features")
		void features() {
		}

		@PostMapping("/api/me/actions")
		void action() {
		}

		@PatchMapping("/api/me/settings")
		void settings() {
		}

		@GetMapping("/api/admin/{name}")
		String admin(@PathVariable String name) {
			return name;
		}

		@GetMapping("/not-api")
		String notApi() {
			return "ok";
		}

		record Me(String name) {
		}

	}

}
