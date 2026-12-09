package fr.evalio.backend.features.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.AcademicYear;
import fr.evalio.backend.features.catalog.Semester;
import fr.evalio.backend.features.catalog.SemesterRepository;
import fr.evalio.backend.features.grades.Enrollment;
import fr.evalio.backend.features.grades.EnrollmentId;
import fr.evalio.backend.features.grades.EnrollmentRepository;
import fr.evalio.backend.features.grades.EnrollmentState;
import fr.evalio.backend.features.grades.Student;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.user.dto.StudentProfileDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MeServiceTest {

	private static final AcademicYear YEAR = new AcademicYear("2026-2027", LocalDate.of(2026, 9, 1),
			LocalDate.of(2027, 8, 31), LocalDate.of(2027, 8, 20));

	private static final Semester S1 = semester("S1", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));

	private static final Semester S2 = semester("S2", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 6, 30));

	private final StudentRepository students = mock(StudentRepository.class);

	private final SemesterRepository semesters = mock(SemesterRepository.class);

	private final EnrollmentRepository enrollments = mock(EnrollmentRepository.class);

	private final UUID studentId = UUID.randomUUID();

	@Test
	void buildsProfileFromStudentCurrentSemesterAndInstitution() {
		givenStudent();
		when(semesters.findForStudent(studentId)).thenReturn(List.of(S1, S2));
		givenGroup(S1, "S1-G2");

		StudentProfileDto profile = service(on(2026, 11, 15)).profile(studentId);

		assertThat(profile).isEqualTo(new StudentProfileDto("Camille", "Martin",
				"camille.martin@etu.umontpellier.fr", "22408751", "BUT Informatique", "S1-G2",
				"IUT Montpellier-Sète", S1.getId()));
	}

	@Test
	void currentSemesterIsTheOneContainingTodayBoundsIncluded() {
		assertThat(MeService.currentSemester(List.of(S1, S2), LocalDate.of(2026, 9, 1))).contains(S1);
		assertThat(MeService.currentSemester(List.of(S1, S2), LocalDate.of(2027, 1, 31))).contains(S1);
		assertThat(MeService.currentSemester(List.of(S1, S2), LocalDate.of(2027, 2, 1))).contains(S2);
	}

	@Test
	void currentSemesterFallsBackToMostRecentOutsideAnySemester() {
		// Été (entre deux années) ou avant la rentrée : le semestre le plus récent, même s'il est dans le futur.
		assertThat(MeService.currentSemester(List.of(S1, S2), LocalDate.of(2027, 7, 15))).contains(S2);
		assertThat(MeService.currentSemester(List.of(S2, S1), LocalDate.of(2026, 8, 1))).contains(S2);
	}

	@Test
	void groupComesFromEnrollmentInCurrentSemester() {
		givenStudent();
		when(semesters.findForStudent(studentId)).thenReturn(List.of(S1, S2));
		givenGroup(S1, "S1-G2");
		givenGroup(S2, "S2-G1");

		StudentProfileDto profile = service(on(2027, 3, 10)).profile(studentId);

		assertThat(profile.currentSemesterId()).isEqualTo(S2.getId());
		assertThat(profile.group()).isEqualTo("S2-G1");
	}

	@Test
	void noEnrollmentGivesNullGroupAndSemester() {
		givenStudent();
		when(semesters.findForStudent(studentId)).thenReturn(List.of());

		StudentProfileDto profile = service(on(2026, 11, 15)).profile(studentId);

		assertThat(profile.currentSemesterId()).isNull();
		assertThat(profile.group()).isNull();
		assertThat(profile.firstName()).isEqualTo("Camille");
	}

	@Test
	void missingStudentGives404StudentNotFound() {
		when(students.findById(studentId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service(on(2026, 11, 15)).profile(studentId))
			.isInstanceOfSatisfying(NotFoundException.class,
					ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.STUDENT_NOT_FOUND));
	}

	@Test
	void todayUsesParisTimeZone() {
		givenStudent();
		when(semesters.findForStudent(studentId)).thenReturn(List.of(S1, S2));
		// 1er février 2027 à 0 h 30 à Paris = 31 janvier 23 h 30 UTC : on est déjà en S2.
		Clock clock = Clock.fixed(Instant.parse("2027-01-31T23:30:00Z"), TimeConfig.PARIS_ZONE);

		assertThat(service(clock).profile(studentId).currentSemesterId()).isEqualTo(S2.getId());
	}

	private MeService service(Clock clock) {
		return new MeService(students, semesters, enrollments, properties(), clock);
	}

	private void givenStudent() {
		Student student = new Student(990001, "22408751", "camille.martin@etu.umontpellier.fr", "Camille", "Martin",
				YEAR, Instant.parse("2026-11-01T04:00:00Z"));
		ReflectionTestUtils.setField(student, "id", studentId);
		when(students.findById(studentId)).thenReturn(Optional.of(student));
	}

	private void givenGroup(Semester semester, String group) {
		EnrollmentId id = new EnrollmentId(studentId, semester.getId());
		when(enrollments.findById(id)).thenReturn(Optional.of(new Enrollment(id, group, EnrollmentState.I)));
	}

	private static Clock on(int year, int month, int day) {
		Instant noon = LocalDate.of(year, month, day).atStartOfDay(TimeConfig.PARIS_ZONE).toInstant()
			.plus(Duration.ofHours(12));
		return Clock.fixed(noon, TimeConfig.PARIS_ZONE);
	}

	private static Semester semester(String code, LocalDate start, LocalDate end) {
		Semester semester = new Semester(Math.abs(code.hashCode()), YEAR, code, "Semestre " + code.substring(1),
				start, end, "INFO");
		ReflectionTestUtils.setField(semester, "id", UUID.randomUUID());
		return semester;
	}

	private static EvalioProperties properties() {
		return new EvalioProperties(null, null, null, null, null, null,
				new EvalioProperties.Institution("IUT Montpellier-Sète", "BUT Informatique"));
	}

}
