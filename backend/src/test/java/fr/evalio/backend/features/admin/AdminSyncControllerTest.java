package fr.evalio.backend.features.admin;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.audit.AuditLogger;
import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.AsyncConfig;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.sync.SyncService;
import fr.evalio.backend.features.sync.SyncTrigger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rôles, CSRF, verrou et pagination de {@code /api/admin/sync}, avec la vraie {@code SecurityFilterChain}. */
@WebMvcTest(AdminSyncController.class)
@Import({ SecurityConfig.class, AsyncConfig.class, TimeConfig.class, ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class })
@ActiveProfiles("test")
class AdminSyncControllerTest {

	private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

	private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private SyncService syncService;

	@MockitoBean
	private AdminSyncLauncher launcher;

	@MockitoBean
	private SyncRunRepository runs;

	@MockitoBean
	private AuditLogger audit;

	@Test
	void studentGets403() throws Exception {
		RequestPostProcessor student = as(EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "h", false));

		mockMvc.perform(get("/api/admin/sync/runs").with(student))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.status").value(403));
		mockMvc.perform(get("/api/admin/sync/runs/" + RUN_ID).with(student)).andExpect(status().isForbidden());
		mockMvc.perform(post("/api/admin/sync").with(student).with(csrf())).andExpect(status().isForbidden());

		verifyNoInteractions(syncService, launcher, runs, audit);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/admin/sync/runs"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		mockMvc.perform(post("/api/admin/sync").with(csrf())).andExpect(status().isUnauthorized());

		verifyNoInteractions(syncService, launcher, runs, audit);
	}

	@Test
	void adminStartsSyncAndGets202WithRunId() throws Exception {
		when(syncService.start(SyncTrigger.MANUAL, ADMIN_ID.toString())).thenReturn(RUN_ID);

		mockMvc.perform(post("/api/admin/sync").with(admin()).with(csrf()))
			.andExpect(status().isAccepted())
			.andExpect(header().string("Location", "/api/admin/sync/runs/" + RUN_ID))
			.andExpect(jsonPath("$.runId").value(RUN_ID.toString()));

		verify(launcher).launch(eq(RUN_ID), eq(ADMIN_ID.toString()), any());
		verify(audit).record(ADMIN_ID, AuditLogger.SYNC_TRIGGERED, "sync_run:" + RUN_ID, Map.of());
	}

	@Test
	void startWithoutCsrfGives403() throws Exception {
		mockMvc.perform(post("/api/admin/sync").with(admin())).andExpect(status().isForbidden());

		verifyNoInteractions(syncService, launcher, audit);
	}

	@Test
	void runningSyncGives409SyncRunning() throws Exception {
		when(syncService.start(any(), any())).thenThrow(ConflictException.syncRunning("déjà en cours"));

		mockMvc.perform(post("/api/admin/sync").with(admin()).with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("SYNC_RUNNING"));

		verifyNoInteractions(launcher, audit);
	}

	@Test
	void refusedLaunchReleasesTheRunInsteadOfLeavingItRunning() throws Exception {
		when(syncService.start(any(), any())).thenReturn(RUN_ID);
		RuntimeException rejected = new IllegalStateException("exécuteur saturé");
		doThrow(rejected).when(launcher).launch(eq(RUN_ID), any(), any());

		mockMvc.perform(post("/api/admin/sync").with(admin()).with(csrf())).andExpect(status().isInternalServerError());

		verify(syncService).abandon(RUN_ID, rejected);
	}

	@Test
	void pageSizeIsCappedAt100() throws Exception {
		when(runs.findAll(any(Pageable.class))).thenAnswer(i -> new PageImpl<SyncRun>(List.of(), i.getArgument(0), 0));

		mockMvc.perform(get("/api/admin/sync/runs?size=1000").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.size").value(100));

		assertThat(requestedPage().getPageSize()).isEqualTo(100);
	}

	@Test
	void runsAreListedNewestFirst20ByDefault() throws Exception {
		SyncRun run = SyncRun.start(SyncTrigger.MANUAL, ADMIN_ID.toString(), Instant.parse("2026-12-01T09:00:00Z"));
		when(runs.findAll(any(Pageable.class))).thenAnswer(i -> new PageImpl<>(List.of(run), i.getArgument(0), 41));

		mockMvc.perform(get("/api/admin/sync/runs").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalElements").value(41))
			.andExpect(jsonPath("$.content[0].trigger").value("MANUAL"))
			.andExpect(jsonPath("$.content[0].status").value("RUNNING"))
			.andExpect(jsonPath("$.content[0].startedAt").value("2026-12-01T09:00:00Z"))
			.andExpect(jsonPath("$.content[0].durationMs").doesNotExist())
			// l'auteur du lancement n'est pas exposé ici (il est dans le journal d'audit)
			.andExpect(jsonPath("$.content[0].triggeredBy").doesNotExist());

		Pageable page = requestedPage();
		assertThat(page.getPageSize()).isEqualTo(20);
		assertThat(page.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "startedAt"));
	}

	@Test
	void sortOnAnUnexposedPropertyGives400() throws Exception {
		mockMvc.perform(get("/api/admin/sync/runs?sort=triggeredBy").with(admin()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		verifyNoInteractions(runs);
	}

	@Test
	void unknownRunGives404() throws Exception {
		when(runs.findById(RUN_ID)).thenReturn(Optional.empty());

		mockMvc.perform(get("/api/admin/sync/runs/" + RUN_ID).with(admin()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	private Pageable requestedPage() {
		ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
		verify(runs).findAll(captor.capture());
		return captor.getValue();
	}

	private static RequestPostProcessor admin() {
		return as(EvalioPrincipal.of(ADMIN_ID, null, "h", true));
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
