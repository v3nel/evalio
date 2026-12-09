package fr.evalio.backend.features.user;

import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.user.dto.StudentProfileDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /api/me} avec la vraie configuration de sécurité ; {@link MeService} est simulé. */
@WebMvcTest(MeController.class)
@Import({
		SecurityConfig.class,
		// SessionMaxAgeFilter (filtre inclus dans les tranches @WebMvcTest) a besoin de l'horloge.
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class
})
@ActiveProfiles("test")
class MeControllerTest {

	private static final UUID SEMESTER_ID = UUID.fromString("2f0e6a52-6c1e-4d0b-9a57-3c1f4f1d2e11");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private MeService meService;

	@Test
	void returnsProfileForLinkedStudent() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", false);
		when(meService.profile(principal.studentId())).thenReturn(new StudentProfileDto("Camille", "Martin",
				"camille.martin@etu.umontpellier.fr", "22408751", "BUT Informatique", "S4", "IUT Montpellier-Sète",
				SEMESTER_ID));

		mockMvc.perform(get("/api/me").with(as(principal)))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			// Exactement les 8 champs de StudentProfile (types.ts), rien de plus.
			.andExpect(jsonPath("$", aMapWithSize(8)))
			.andExpect(jsonPath("$.firstName").value("Camille"))
			.andExpect(jsonPath("$.lastName").value("Martin"))
			.andExpect(jsonPath("$.email").value("camille.martin@etu.umontpellier.fr"))
			.andExpect(jsonPath("$.nip").value("22408751"))
			.andExpect(jsonPath("$.formation").value("BUT Informatique"))
			.andExpect(jsonPath("$.group").value("S4"))
			.andExpect(jsonPath("$.campus").value("IUT Montpellier-Sète"))
			.andExpect(jsonPath("$.currentSemesterId").value(SEMESTER_ID.toString()));
		// Le studentId vient du principal, jamais de la requête.
		verify(meService).profile(principal.studentId());
	}

	@Test
	void studentWithoutEnrollmentGetsNullGroupAndSemester() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", false);
		when(meService.profile(principal.studentId())).thenReturn(new StudentProfileDto("Camille", "Martin",
				"camille.martin@etu.umontpellier.fr", "22408751", "BUT Informatique", null, "IUT Montpellier-Sète",
				null));

		// Les champs sont présents (null), jamais absents : le front lit toujours les 8 clés.
		mockMvc.perform(get("/api/me").with(as(principal)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", aMapWithSize(8)))
			.andExpect(jsonPath("$.group").value(nullValue()))
			.andExpect(jsonPath("$.currentSemesterId").value(nullValue()));
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		verifyNoInteractions(meService);
	}

	@Test
	void userWithoutStudentGets403StudentNotFound() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false);

		mockMvc.perform(get("/api/me").with(as(principal)))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		verifyNoInteractions(meService);
	}

	@Test
	void adminWithoutStudentGets403StudentNotFound() throws Exception {
		EvalioPrincipal admin = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", true);

		mockMvc.perform(get("/api/me").with(as(admin)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
		verifyNoInteractions(meService);
	}

	@Test
	void purgedStudentGets404StudentNotFound() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", false);
		when(meService.profile(any())).thenThrow(NotFoundException.student("Fiche étudiant introuvable."));

		mockMvc.perform(get("/api/me").with(as(principal)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
