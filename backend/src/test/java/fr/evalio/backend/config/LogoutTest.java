package fr.evalio.backend.config;

import java.util.List;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.features.auth.cas.CasLogoutHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Déconnexion {@code POST /api/auth/logout} (CAS désactivé, profil {@code test}). */
@WebMvcTest(controllers = SecurityConfigTest.SecuredTestController.class)
@Import({
		SecurityConfig.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class,
		SecurityConfigTest.SecuredTestController.class
})
@ActiveProfiles("test")
class LogoutTest {

	private static final String LOGOUT = SecurityConfig.LOGOUT_PATH;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void logoutWithCsrfGives204AndExpiresCookies() throws Exception {
		mockMvc.perform(post(LOGOUT).with(csrf()).with(user("a")))
			.andExpect(status().isNoContent())
			.andExpect(header().doesNotExist("Location"))
			.andExpect(content().string(""))
			.andExpect(cookie().maxAge("EVALIO_SESSION", 0))
			.andExpect(cookie().maxAge("XSRF-TOKEN", 0))
			// CAS désactivé : pas d'URL de déconnexion de l'ENT.
			.andExpect(header().doesNotExist(CasLogoutHandler.LOGOUT_URL_HEADER));
	}

	@Test
	void logoutWithoutCsrfGives403() throws Exception {
		MockHttpSession session = authenticatedSession("alice");

		mockMvc.perform(post(LOGOUT).session(session))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("CSRF"));

		// La session n'a pas été fermée.
		assertThat(session.isInvalid()).isFalse();
		mockMvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
	}

	@Test
	void logoutWithoutSessionGives204() throws Exception {
		mockMvc.perform(post(LOGOUT).with(csrf()))
			.andExpect(status().isNoContent())
			.andExpect(cookie().maxAge("EVALIO_SESSION", 0));
	}

	@Test
	void logoutIsIdempotent() throws Exception {
		MockHttpSession session = authenticatedSession("alice");

		mockMvc.perform(post(LOGOUT).session(session).with(csrf())).andExpect(status().isNoContent());
		mockMvc.perform(post(LOGOUT).session(session).with(csrf())).andExpect(status().isNoContent());
	}

	@Test
	void logoutInvalidatesSessionThenApiGives401() throws Exception {
		MockHttpSession session = authenticatedSession("alice");
		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("alice"));

		mockMvc.perform(post(LOGOUT).session(session).with(csrf()))
			.andExpect(status().isNoContent());

		assertThat(session.isInvalid()).isTrue();
		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void getOnLogoutUrlDoesNotLogOut() throws Exception {
		MockHttpSession session = authenticatedSession("alice");

		mockMvc.perform(get(LOGOUT).session(session))
			.andExpect(status().is4xxClientError());

		assertThat(session.isInvalid()).isFalse();
		mockMvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
	}

	/** Session telle que l'écrit un vrai login : contexte de sécurité sauvé sous la clé de Spring Security. */
	private static MockHttpSession authenticatedSession(String name) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
				new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(name, null,
						List.of(new SimpleGrantedAuthority("ROLE_STUDENT")))));
		return session;
	}

}
