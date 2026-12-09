package fr.evalio.backend.features.admin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.AsyncConfig;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.retention.PurgeReport;
import fr.evalio.backend.features.retention.RetentionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rôles, CSRF, dry-run par défaut et erreurs de {@code POST /api/admin/retention/purge}, avec la vraie chaîne. */
@WebMvcTest(AdminRetentionController.class)
@Import({ SecurityConfig.class, AsyncConfig.class, TimeConfig.class, ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class })
@ActiveProfiles("test")
class AdminRetentionControllerTest {

	private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

	private static final String URL = "/api/admin/retention/purge";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private RetentionService retentionService;

	@Test
	void studentGets403() throws Exception {
		RequestPostProcessor student = as(EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "h", false));

		mockMvc.perform(post(URL).param("academicYear", "2026-2027").param("dryRun", "false").with(student).with(csrf()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.status").value(403));

		verifyNoInteractions(retentionService);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(post(URL).param("academicYear", "2026-2027").with(csrf()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

		verifyNoInteractions(retentionService);
	}

	@Test
	void withoutCsrfTokenGives403EvenForAnAdmin() throws Exception {
		mockMvc.perform(post(URL).param("academicYear", "2026-2027").param("dryRun", "false").with(admin()))
			.andExpect(status().isForbidden());

		verifyNoInteractions(retentionService);
	}

	@Test
	void getIsNotAllowed() throws Exception {
		mockMvc.perform(get(URL).param("academicYear", "2026-2027").with(admin()))
			.andExpect(status().isMethodNotAllowed());

		verifyNoInteractions(retentionService);
	}

	@Test
	void dryRunIsTheDefault() throws Exception {
		when(retentionService.purge("2026-2027", true, ADMIN_ID)).thenReturn(report(true));

		mockMvc.perform(post(URL).param("academicYear", "2026-2027").with(admin()).with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.academicYear").value("2026-2027"))
			.andExpect(jsonPath("$.dryRun").value(true))
			.andExpect(jsonPath("$.deleted.grade").value(43))
			.andExpect(jsonPath("$.deleted.student").value(3))
			.andExpect(jsonPath("$.deleted.app_user_unlinked").value(0));

		verify(retentionService).purge("2026-2027", true, ADMIN_ID);
	}

	@Test
	void explicitDryRunFalseDeletes() throws Exception {
		when(retentionService.purge("2026-2027", false, ADMIN_ID)).thenReturn(report(false));

		mockMvc.perform(post(URL).param("academicYear", "2026-2027").param("dryRun", "false").with(admin()).with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.dryRun").value(false));

		verify(retentionService).purge("2026-2027", false, ADMIN_ID);
	}

	@Test
	void unknownYearGives404() throws Exception {
		when(retentionService.purge(anyString(), anyBoolean(), any()))
			.thenThrow(new NotFoundException("Année universitaire introuvable"));

		mockMvc.perform(post(URL).param("academicYear", "2020-2021").with(admin()).with(csrf()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void openYearGives409() throws Exception {
		when(retentionService.purge(anyString(), anyBoolean(), any()))
			.thenThrow(new ConflictException("Année universitaire pas encore close"));

		mockMvc.perform(post(URL).param("academicYear", "2027-2028").param("dryRun", "false").with(admin()).with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("CONFLICT"));
	}

	@Test
	void runningSyncGives409SyncRunning() throws Exception {
		when(retentionService.purge(anyString(), anyBoolean(), any()))
			.thenThrow(ConflictException.syncRunning("Une synchronisation est en cours : purge reportée"));

		mockMvc.perform(post(URL).param("academicYear", "2026-2027").param("dryRun", "false").with(admin()).with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SYNC_RUNNING"));
	}

	@Test
	void malformedYearGives400WithoutCallingTheService() throws Exception {
		mockMvc.perform(post(URL).param("academicYear", "2026").with(admin()).with(csrf()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(post(URL).param("academicYear", "x'; drop table student;--").with(admin()).with(csrf()))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(retentionService);
	}

	@Test
	void missingYearOrBadDryRunGives400() throws Exception {
		mockMvc.perform(post(URL).with(admin()).with(csrf())).andExpect(status().isBadRequest());
		mockMvc.perform(post(URL).param("academicYear", "2026-2027").param("dryRun", "peut-etre")
			.with(admin())
			.with(csrf())).andExpect(status().isBadRequest());

		verifyNoInteractions(retentionService);
	}

	private static PurgeReport report(boolean dryRun) {
		Map<String, Long> deleted = new LinkedHashMap<>();
		deleted.put("grade", 43L);
		deleted.put("student", 3L);
		deleted.put("app_user_unlinked", 0L);
		return new PurgeReport("2026-2027", dryRun, deleted);
	}

	private static RequestPostProcessor admin() {
		return as(EvalioPrincipal.of(ADMIN_ID, null, "h", true));
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
