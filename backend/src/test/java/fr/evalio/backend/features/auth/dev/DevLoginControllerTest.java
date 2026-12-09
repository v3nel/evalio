package fr.evalio.backend.features.auth.dev;

import java.util.UUID;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.AccountProvisioner;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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

	@MockitoBean
	private AccountProvisioner provisioner;

	private final UUID studentId = UUID.randomUUID();

	@BeforeEach
	void provisionLikeTheRealLogin() {
		// Par défaut : un compte lié à un étudiant, différent pour chaque cas_uid.
		when(provisioner.login(anyString(), any(), any())).thenAnswer(call -> EvalioPrincipal
			.of(UUID.nameUUIDFromBytes(call.<String>getArgument(0).getBytes()), studentId, "abcd1234", false));
	}

	@Test
	void devLoginCreatesAnAuthenticatedStudentSession() throws Exception {
		MockHttpSession session = login("alice");

		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.studentId").value(studentId.toString()));

		mockMvc.perform(get("/api/admin/sync").session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void numericAsIsUsedAsTheSimulatedNip() throws Exception {
		login("22408751");

		verify(provisioner).login("22408751", "22408751", null);
	}

	@Test
	void explicitNipAndEmailAreForwarded() throws Exception {
		mockMvc.perform(get("/api/dev/login").param("as", "cmartin").param("nip", "22408751")
			.param("email", "camille.martin@etu.umontpellier.fr"))
			.andExpect(status().isOk());

		verify(provisioner).login("cmartin", "22408751", "camille.martin@etu.umontpellier.fr");
	}

	@Test
	void nonNumericAsWithoutNipSendsNoNip() throws Exception {
		login("alice");

		verify(provisioner).login(eq("alice"), isNull(), isNull());
	}

	@Test
	void unlinkedAccountGets403StudentNotFoundOnMe() throws Exception {
		when(provisioner.login(eq("dev-admin"), any(), any()))
			.thenReturn(EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", true));

		MockHttpSession session = (MockHttpSession) mockMvc.perform(get("/api/dev/login").param("as", "dev-admin"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles[0]").value("ROLE_ADMIN"))
			.andExpect(jsonPath("$.studentId").doesNotExist())
			.andReturn()
			.getRequest()
			.getSession(false);

		mockMvc.perform(get("/api/me").session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		mockMvc.perform(get("/api/admin/sync").session(session))
			.andExpect(status().isOk());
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
			.andExpect(jsonPath("$.studentId").value(studentId.toString()))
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
		Me me(@AuthenticationPrincipal EvalioPrincipal me) {
			return new Me(me.requireStudentId());
		}

		@GetMapping("/api/admin/sync")
		void adminOnly() {
		}

		record Me(UUID studentId) {
		}

	}

}
