package fr.evalio.backend.features.auth.dev;

import java.security.Principal;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = { DevLoginController.class, DevLoginControllerTest.WhoAmIController.class })
@Import({
		SecurityConfig.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class,
		DevLoginControllerTest.WhoAmIController.class
})
@ActiveProfiles("dev")
class DevLoginControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void devLoginCreatesAnAuthenticatedStudentSession() throws Exception {
		MockHttpSession session = login("alice");

		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("alice"));

		mockMvc.perform(get("/api/admin/sync").session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void devLoginChangesAnExistingSessionId() throws Exception {
		MockHttpSession session = new MockHttpSession();
		String before = session.getId();

		mockMvc.perform(get("/api/dev/login").param("as", "bob").session(session).with(request -> {
			// Simule le cookie de session envoyé par le navigateur.
			request.setRequestedSessionId(before);
			return request;
		}))
			.andExpect(status().isOk());

		assertThat(session.getId()).isNotEqualTo(before);
	}

	@Test
	void secondLoginExpiresTheFirstSession() throws Exception {
		MockHttpSession first = login("carol");
		MockHttpSession second = login("carol");

		mockMvc.perform(get("/api/me").session(second))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/me").session(first))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void devLoginRejectsInvalidCasUid() throws Exception {
		mockMvc.perform(get("/api/dev/login").param("as", "bad uid!"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
	}

	private MockHttpSession login(String casUid) throws Exception {
		MockHttpSession session = (MockHttpSession) mockMvc.perform(get("/api/dev/login").param("as", casUid))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.casUid").value(casUid))
			.andExpect(jsonPath("$.roles[0]").value("ROLE_STUDENT"))
			.andReturn()
			.getRequest()
			.getSession(false);
		assertThat(session).isNotNull();
		return session;
	}

	@RestController
	static class WhoAmIController {

		@GetMapping("/api/me")
		Me me(Principal principal) {
			return new Me(principal.getName());
		}

		@GetMapping("/api/admin/sync")
		void adminOnly() {
		}

		record Me(String name) {
		}

	}

}
