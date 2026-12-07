package fr.evalio.backend.features.user;

import java.util.UUID;

import fr.evalio.backend.common.error.ApiExceptionHandler;
import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.user.dto.SettingsPatch;
import fr.evalio.backend.features.user.dto.UserSettingsDto;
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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET} et {@code PATCH /api/me/settings} avec la vraie configuration de sécurité ; le service est simulé. */
@WebMvcTest(SettingsController.class)
@Import({
		SecurityConfig.class,
		// SessionMaxAgeFilter (filtre inclus dans les tranches @WebMvcTest) a besoin de l'horloge.
		TimeConfig.class,
		// Traduit les erreurs de lecture du corps (champ inconnu, mauvais type) en 400 VALIDATION.
		ApiExceptionHandler.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class
})
@ActiveProfiles("test")
class SettingsControllerTest {

	private final EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234",
			false);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private SettingsService settingsService;

	@Test
	void getReturnsExactlyTheTwoSettingsOfTypesTs() throws Exception {
		when(settingsService.get(principal.userId())).thenReturn(new UserSettingsDto(Theme.SYSTEM, false));

		mockMvc.perform(get("/api/me/settings").with(as(principal)))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			// Même JSON que UserSettings de types.ts : thème en minuscules, rien d'autre.
			.andExpect(jsonPath("$", aMapWithSize(2)))
			.andExpect(jsonPath("$.theme").value("system"))
			.andExpect(jsonPath("$.notifyOnNewGrade").value(false));
		// L'identifiant vient du principal, jamais de la requête.
		verify(settingsService).get(principal.userId());
	}

	@Test
	void patchThemeOnly() throws Exception {
		when(settingsService.patch(any(), any())).thenReturn(new UserSettingsDto(Theme.DARK, true));

		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"dark\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.theme").value("dark"))
			.andExpect(jsonPath("$.notifyOnNewGrade").value(true));
		// Le champ absent arrive null (« ne pas modifier »), pas false.
		verify(settingsService).patch(principal.userId(), new SettingsPatch(Theme.DARK, null));
	}

	@Test
	void patchNotifyOnly() throws Exception {
		when(settingsService.patch(any(), any())).thenReturn(new UserSettingsDto(Theme.LIGHT, true));

		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"notifyOnNewGrade\":true}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.theme").value("light"))
			.andExpect(jsonPath("$.notifyOnNewGrade").value(true));
		verify(settingsService).patch(principal.userId(), new SettingsPatch(null, true));
	}

	@Test
	void emptyPatchIsAccepted() throws Exception {
		when(settingsService.patch(any(), any())).thenReturn(new UserSettingsDto(Theme.SYSTEM, false));

		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isOk());
		verify(settingsService).patch(principal.userId(), new SettingsPatch(null, null));
	}

	@Test
	void invalidThemeGives400Validation() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"blue\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0].field").value("theme"))
			// La valeur saisie n'est pas recopiée dans la réponse.
			.andExpect(content().string(not(containsString("blue"))));
		verifyNoInteractions(settingsService);
	}

	@Test
	void themeIsCaseSensitive() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"DARK\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("theme"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void unknownFieldGives400() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"color\":\"red\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors[0].field").value("color"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void unknownFieldNextToValidOneChangesNothing() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"dark\",\"role\":\"ADMIN\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void wrongTypeGives400() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"notifyOnNewGrade\":\"oui\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.errors[0].field").value("notifyOnNewGrade"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void malformedJsonGives400() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{ nope"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void patchWithoutCsrfGives403() throws Exception {
		mockMvc.perform(patch("/api/me/settings").with(as(principal))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"dark\"}"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("CSRF"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void putIsNotSupported() throws Exception {
		mockMvc.perform(put("/api/me/settings").with(as(principal)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"dark\",\"notifyOnNewGrade\":false}"))
			.andExpect(status().isMethodNotAllowed());
		verifyNoInteractions(settingsService);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/me/settings"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		verifyNoInteractions(settingsService);
	}

	@Test
	void userWithoutStudentCanReadAndWriteTheirSettings() throws Exception {
		// Admin sans fiche étudiante : les réglages sont ceux du compte, la route n'exige pas ROLE_STUDENT.
		EvalioPrincipal admin = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", true);
		when(settingsService.get(admin.userId())).thenReturn(new UserSettingsDto(Theme.SYSTEM, false));
		when(settingsService.patch(any(), any())).thenReturn(new UserSettingsDto(Theme.DARK, false));

		mockMvc.perform(get("/api/me/settings").with(as(admin)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.theme").value("system"));
		mockMvc.perform(patch("/api/me/settings").with(as(admin)).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"theme\":\"dark\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.theme").value("dark"));
		verify(settingsService).patch(admin.userId(), new SettingsPatch(Theme.DARK, null));
	}

	@Test
	void studentlessNonAdminUserCanAlsoUseSettings() throws Exception {
		EvalioPrincipal unlinked = EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false);
		when(settingsService.get(unlinked.userId())).thenReturn(new UserSettingsDto(Theme.SYSTEM, false));

		mockMvc.perform(get("/api/me/settings").with(as(unlinked)))
			.andExpect(status().isOk());
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
