package fr.evalio.backend.features.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import fr.evalio.backend.common.audit.AuditLogEntry;
import fr.evalio.backend.common.audit.AuditLogReader;
import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.AsyncConfig;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAuditController.class)
@Import({ SecurityConfig.class, AsyncConfig.class, TimeConfig.class, ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class })
@ActiveProfiles("test")
class AdminAuditControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AuditLogReader reader;

	@Test
	void studentGets403() throws Exception {
		mockMvc.perform(get("/api/admin/audit").with(as(EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "h", false))))
			.andExpect(status().isForbidden());

		verifyNoInteractions(reader);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/admin/audit")).andExpect(status().isUnauthorized());
	}

	@Test
	void adminGetsAPageCappedAt100() throws Exception {
		UUID actor = UUID.randomUUID();
		AuditLogEntry entry = new AuditLogEntry(UUID.randomUUID(), Instant.parse("2026-12-01T09:00:00Z"), actor,
				"SYNC_TRIGGERED", "sync_run:abc", null);
		when(reader.page(any(Pageable.class))).thenAnswer(i -> new PageImpl<>(List.of(entry), i.getArgument(0), 1));

		mockMvc.perform(get("/api/admin/audit?size=1000").with(as(EvalioPrincipal.of(actor, null, "h", true))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.size").value(100))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].action").value("SYNC_TRIGGERED"))
			.andExpect(jsonPath("$.content[0].actorUserId").value(actor.toString()))
			.andExpect(jsonPath("$.content[0].target").value("sync_run:abc"));

		ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
		verify(reader).page(captor.capture());
		assertThat(captor.getValue().getPageSize()).isEqualTo(100);
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
