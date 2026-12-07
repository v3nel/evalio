package fr.evalio.backend.features.admin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lancement manuel de bout en bout : vraie chaîne de sécurité, vrai thread {@code @Async}, PostgreSQL
 * (Testcontainers) et source mock (2 semestres, 3 étudiants).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AdminSyncIT {

	/**
	 * Horloge qui avance normalement mais part du 1er décembre 2026 : les données mock (année 2026-2027, purgée le
	 * 20 août 2027) restent synchronisables quelle que soit la date d'exécution des tests.
	 */
	@TestConfiguration(proxyBeanMethods = false)
	static class FixedYearClock {

		@Bean
		@Primary
		Clock testClock() {
			Instant anchor = Instant.parse("2026-12-01T09:00:00Z");
			return Clock.offset(Clock.system(TimeConfig.PARIS_ZONE), Duration.between(Instant.now(), anchor));
		}

	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcClient jdbc;

	private UUID adminId;

	@BeforeEach
	void seed() {
		jdbc.sql("delete from audit_log").update();
		jdbc.sql("delete from sync_run").update();
		jdbc.sql("delete from app_user").update();
		adminId = jdbc.sql("""
				insert into app_user (cas_uid, role, last_login_at) values ('prof.admin', 'ADMIN', now())
				returning id""").query(UUID.class).single();
	}

	@Test
	void postStartsAnAsyncRunThatEndsInSuccess() throws Exception {
		String body = mockMvc.perform(post("/api/admin/sync").with(admin()).with(csrf()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.runId").exists())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String runId = JsonPath.read(body, "$.runId");

		// Le run existe tout de suite (créé avant le lancement asynchrone), puis passe à SUCCESS.
		await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100)).untilAsserted(() -> mockMvc
			.perform(get("/api/admin/sync/runs/" + runId).with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUCCESS")));

		mockMvc.perform(get("/api/admin/sync/runs/" + runId).with(admin()))
			.andExpect(jsonPath("$.id").value(runId))
			.andExpect(jsonPath("$.trigger").value("MANUAL"))
			.andExpect(jsonPath("$.finishedAt").exists())
			.andExpect(jsonPath("$.durationMs").isNumber())
			.andExpect(jsonPath("$.students").value(3))
			.andExpect(jsonPath("$.gradesUpserted").value(43))
			.andExpect(jsonPath("$.errors").value(0));

		// Historique : le run y figure, avec la pagination par défaut.
		mockMvc.perform(get("/api/admin/sync/runs").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[*].id", hasItem(runId)));

		// L'auteur est pseudonymisé dans sync_run, et le lancement est tracé dans audit_log.
		assertThat(jdbc.sql("select triggered_by from sync_run where id = :id")
			.param("id", UUID.fromString(runId))
			.query(String.class)
			.single()).isEqualTo(adminId.toString());
		List<Map<String, Object>> audit = jdbc.sql("select actor_user_id, action, target from audit_log")
			.query()
			.listOfRows();
		assertThat(audit).singleElement().satisfies(row -> {
			assertThat(row.get("actor_user_id")).isEqualTo(adminId);
			assertThat(row.get("action")).isEqualTo("SYNC_TRIGGERED");
			assertThat(row.get("target")).isEqualTo("sync_run:" + runId);
		});

		mockMvc.perform(get("/api/admin/audit").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].action").value("SYNC_TRIGGERED"))
			.andExpect(jsonPath("$.content[0].actorUserId").value(adminId.toString()));

		mockMvc.perform(get("/api/admin/status").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lastSuccessAt").exists())
			.andExpect(jsonPath("$.lastRun.id").value(runId))
			.andExpect(jsonPath("$.counts.students").value(3))
			.andExpect(jsonPath("$.counts.grades").value(43))
			.andExpect(jsonPath("$.academicYears[0].label").value("2026-2027"))
			.andExpect(jsonPath("$.nextPurgeOn").exists());
	}

	@Test
	void secondPostWhileARunIsRunningGives409() throws Exception {
		jdbc.sql("insert into sync_run (trigger, status, started_at) values ('SCHEDULED', 'RUNNING', now())").update();

		mockMvc.perform(post("/api/admin/sync").with(admin()).with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SYNC_RUNNING"));

		assertThat(jdbc.sql("select count(*) from sync_run").query(Long.class).single()).isEqualTo(1L);
		assertThat(jdbc.sql("select count(*) from audit_log").query(Long.class).single()).isZero();
	}

	@Test
	void studentCannotStartASync() throws Exception {
		// Compte existant (sinon AccountStillValidFilter répond 401) mais sans le rôle ADMIN.
		UUID studentAccount = jdbc.sql("""
				insert into app_user (cas_uid, role, last_login_at) values ('etudiant', 'STUDENT', now())
				returning id""").query(UUID.class).single();
		RequestPostProcessor student = as(EvalioPrincipal.of(studentAccount, null, "h", false));

		mockMvc.perform(post("/api/admin/sync").with(student).with(csrf())).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/status").with(student)).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/audit").with(student)).andExpect(status().isForbidden());
	}

	private RequestPostProcessor admin() {
		return as(EvalioPrincipal.of(adminId, null, "h", true));
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
