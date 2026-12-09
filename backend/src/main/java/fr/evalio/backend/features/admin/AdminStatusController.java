package fr.evalio.backend.features.admin;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;

import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.features.admin.dto.AdminStatusDto;
import fr.evalio.backend.features.admin.dto.AdminStatusDto.AcademicYearStatus;
import fr.evalio.backend.features.admin.dto.AdminStatusDto.Counts;
import fr.evalio.backend.features.admin.dto.SyncRunDto;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import fr.evalio.backend.features.grades.GradeRepository;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.scodoc.ScoDocHealthIndicator;
import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.sync.SyncSchedule;
import fr.evalio.backend.features.sync.SyncStatus;
import fr.evalio.backend.features.user.AppUserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.health.contributor.Status;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** État général d'Evalio : dernière synchro, joignabilité de ScoDoc, volumes, années et purge. */
@RestController
@RequestMapping("/api/admin/status")
@Tag(name = "Administration")
@ProtectedApi
@PreAuthorize("hasRole('ADMIN')")
public class AdminStatusController {

	private final SyncRunRepository runs;

	private final ScoDocHealthIndicator scoDocHealth;

	private final StudentRepository students;

	private final AppUserRepository users;

	private final GradeRepository grades;

	private final AcademicYearRepository academicYears;

	private final SyncSchedule schedule;

	private final Clock clock;

	public AdminStatusController(SyncRunRepository runs, ScoDocHealthIndicator scoDocHealth,
			StudentRepository students, AppUserRepository users, GradeRepository grades,
			AcademicYearRepository academicYears, SyncSchedule schedule, Clock clock) {
		this.runs = runs;
		this.scoDocHealth = scoDocHealth;
		this.students = students;
		this.users = users;
		this.grades = grades;
		this.academicYears = academicYears;
		this.schedule = schedule;
		this.clock = clock;
	}

	@GetMapping
	@Operation(operationId = "getAdminStatus", summary = "État d'Evalio",
			description = "Dernière synchronisation, joignabilité de ScoDoc, volumes, années universitaires et prochaine purge.")
	@ApiResponse(responseCode = "200", description = "OK")
	public AdminStatusDto status() {
		LocalDate today = LocalDate.now(clock);
		List<AcademicYearStatus> years = academicYears.findAll(Sort.by("startDate"))
			.stream()
			.map(y -> new AcademicYearStatus(y.getLabel(), y.getStartDate(), y.getEndDate(), y.getPurgeOn(),
					!today.isBefore(y.getPurgeOn())))
			.toList();
		return new AdminStatusDto(
				runs.findFirstByStatusInOrderByFinishedAtDesc(List.of(SyncStatus.SUCCESS))
					.map(SyncRun::getFinishedAt)
					.orElse(null),
				runs.findFirstByOrderByStartedAtDesc().map(SyncRunDto::from).orElse(null),
				scoDocHealth.health().getStatus() == Status.UP,
				new Counts(students.count(), users.countByStudentIdIsNotNull(), grades.count()),
				years,
				years.stream()
					.map(AcademicYearStatus::purgeOn)
					.filter(d -> !d.isBefore(today))
					.min(Comparator.naturalOrder())
					.orElse(null),
				schedule.nextTrigger().map(ZonedDateTime::toOffsetDateTime).orElse(null));
	}

}
