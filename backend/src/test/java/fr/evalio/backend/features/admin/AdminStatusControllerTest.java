package fr.evalio.backend.features.admin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.config.AsyncConfig;
import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.catalog.AcademicYear;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import fr.evalio.backend.features.grades.GradeRepository;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.scodoc.ScoDocHealthIndicator;
import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.sync.SyncSchedule;
import fr.evalio.backend.features.sync.SyncStatus;
import fr.evalio.backend.features.sync.SyncTrigger;
import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import fr.evalio.backend.features.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminStatusController.class)
@Import({ SecurityConfig.class, AsyncConfig.class, TimeConfig.class, ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class })
@ActiveProfiles("test")
class AdminStatusControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private SyncRunRepository runs;

	@MockitoBean
	private ScoDocHealthIndicator scoDocHealth;

	@MockitoBean
	private StudentRepository students;

	@MockitoBean
	private AppUserRepository users;

	@MockitoBean
	private GradeRepository grades;

	@MockitoBean
	private AcademicYearRepository academicYears;

	@MockitoBean
	private SyncSchedule schedule;

	@Test
	void studentGets403() throws Exception {
		EvalioPrincipal student = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "h", false);
		accountExists(student);

		mockMvc.perform(get("/api/admin/status").with(as(student))).andExpect(status().isForbidden());

		verifyNoInteractions(runs, scoDocHealth, students, grades, academicYears, schedule);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get("/api/admin/status")).andExpect(status().isUnauthorized());
	}

	@Test
	void adminGetsTheGlobalStatus() throws Exception {
		SyncRun last = SyncRun.start(SyncTrigger.SCHEDULED, "system", Instant.parse("2026-12-01T09:00:00Z"));
		last.finish(SyncStatus.SUCCESS, Instant.parse("2026-12-01T09:00:12Z"), 3, 43, 0, null);
		when(runs.findFirstByStatusInOrderByFinishedAtDesc(any())).thenReturn(Optional.of(last));
		when(runs.findFirstByOrderByStartedAtDesc()).thenReturn(Optional.of(last));
		when(scoDocHealth.health()).thenReturn(Health.up().build());
		when(students.count()).thenReturn(120L);
		when(users.countByStudentIdIsNotNull()).thenReturn(80L);
		when(grades.count()).thenReturn(4300L);
		when(academicYears.findAll(any(Sort.class))).thenReturn(List.of(
				new AcademicYear("2019-2020", LocalDate.of(2019, 9, 1), LocalDate.of(2020, 8, 31),
						LocalDate.of(2020, 8, 20)),
				new AcademicYear("2098-2099", LocalDate.of(2098, 9, 1), LocalDate.of(2099, 8, 31),
						LocalDate.of(2099, 8, 20))));
		when(schedule.nextTrigger())
			.thenReturn(Optional.of(ZonedDateTime.of(2099, 1, 5, 7, 30, 0, 0, TimeConfig.PARIS_ZONE)));

		mockMvc.perform(get("/api/admin/status").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lastSuccessAt").value("2026-12-01T09:00:12Z"))
			.andExpect(jsonPath("$.lastRun.status").value("SUCCESS"))
			.andExpect(jsonPath("$.lastRun.durationMs").value(12000))
			.andExpect(jsonPath("$.scodocReachable").value(true))
			.andExpect(jsonPath("$.counts.students").value(120))
			.andExpect(jsonPath("$.counts.linkedAccounts").value(80))
			.andExpect(jsonPath("$.counts.grades").value(4300))
			.andExpect(jsonPath("$.academicYears.length()").value(2))
			.andExpect(jsonPath("$.academicYears[0].label").value("2019-2020"))
			.andExpect(jsonPath("$.academicYears[0].purgeDue").value(true))
			.andExpect(jsonPath("$.academicYears[1].purgeOn").value("2099-08-20"))
			.andExpect(jsonPath("$.academicYears[1].purgeDue").value(false))
			.andExpect(jsonPath("$.nextPurgeOn").value("2099-08-20"))
			.andExpect(jsonPath("$.nextScheduledSyncAt").value("2099-01-05T07:30:00+01:00"));
	}

	@Test
	void emptyDatabaseAndUnreachableScoDocGiveNullsAndZeros() throws Exception {
		when(runs.findFirstByStatusInOrderByFinishedAtDesc(any())).thenReturn(Optional.empty());
		when(runs.findFirstByOrderByStartedAtDesc()).thenReturn(Optional.empty());
		when(scoDocHealth.health()).thenReturn(Health.down().build());
		when(academicYears.findAll(any(Sort.class))).thenReturn(List.of());
		when(schedule.nextTrigger()).thenReturn(Optional.empty());

		mockMvc.perform(get("/api/admin/status").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lastSuccessAt").doesNotExist())
			.andExpect(jsonPath("$.lastRun").doesNotExist())
			.andExpect(jsonPath("$.scodocReachable").value(false))
			.andExpect(jsonPath("$.counts.students").value(0))
			.andExpect(jsonPath("$.academicYears").isEmpty())
			.andExpect(jsonPath("$.nextPurgeOn").doesNotExist())
			.andExpect(jsonPath("$.nextScheduledSyncAt").doesNotExist());
	}

	private RequestPostProcessor admin() {
		EvalioPrincipal admin = EvalioPrincipal.of(UUID.randomUUID(), null, "h", true);
		accountExists(admin);
		return as(admin);
	}

	/** {@code AccountStillValidFilter} (actif dès qu'un {@code AppUserRepository} existe) relit le compte à chaque requête. */
	private void accountExists(EvalioPrincipal principal) {
		when(users.findById(principal.userId())).thenReturn(Optional.of(
				new AppUser("cas-uid", principal.studentId(), principal.isAdmin() ? Role.ADMIN : Role.STUDENT,
						Instant.parse("2026-12-01T09:00:00Z"))));
	}

	private static RequestPostProcessor as(EvalioPrincipal principal) {
		return authentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
	}

}
