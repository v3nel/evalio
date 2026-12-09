package fr.evalio.backend.features.catalog;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.dto.SemesterDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SemesterQueryServiceTest {

	private static final AcademicYear YEAR = new AcademicYear("2026-2027", LocalDate.of(2026, 9, 1),
			LocalDate.of(2027, 8, 31), LocalDate.of(2027, 8, 20));

	private static final Semester S1 = semester("S1", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));

	private static final Semester S2 = semester("S2", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 6, 30));

	private final SemesterRepository repository = mock(SemesterRepository.class);

	private final UUID studentId = UUID.randomUUID();

	@Test
	void mapsSemestersWithAcademicYearLabelAndCurrentFlag() {
		when(repository.findForStudent(studentId)).thenReturn(List.of(S1, S2));

		List<SemesterDto> result = service(on(2026, 11, 15)).semestersOf(studentId);

		assertThat(result).containsExactly(
				new SemesterDto(S1.getId(), "S1", "Semestre S1", "2026-2027", S1.getStartDate(), S1.getEndDate(), true),
				new SemesterDto(S2.getId(), "S2", "Semestre S2", "2026-2027", S2.getStartDate(), S2.getEndDate(),
						false));
	}

	@Test
	void emptyWhenNoEnrollment() {
		when(repository.findForStudent(studentId)).thenReturn(List.of());

		assertThat(service(on(2026, 11, 15)).semestersOf(studentId)).isEmpty();
	}

	@Test
	void noSemesterIsCurrentBetweenTwoSemesters() {
		when(repository.findForStudent(studentId)).thenReturn(List.of(S1, S2));

		// Pas de repli sur « le plus récent » ici (contrairement à currentSemesterId de /api/me).
		assertThat(service(on(2027, 7, 15)).semestersOf(studentId)).extracting(SemesterDto::isCurrent)
			.containsOnly(false);
	}

	@Test
	void currentBoundsAreInclusive() {
		assertThat(SemesterQueryService.containing(List.of(S1, S2), LocalDate.of(2026, 9, 1))).contains(S1);
		assertThat(SemesterQueryService.containing(List.of(S1, S2), LocalDate.of(2027, 1, 31))).contains(S1);
		assertThat(SemesterQueryService.containing(List.of(S1, S2), LocalDate.of(2027, 2, 1))).contains(S2);
		assertThat(SemesterQueryService.containing(List.of(S1, S2), LocalDate.of(2026, 8, 31))).isEmpty();
	}

	@Test
	void mostRecentWinsWhenSemestersOverlap() {
		Semester overlapping = semester("S1bis", LocalDate.of(2026, 11, 1), LocalDate.of(2027, 2, 28));
		when(repository.findForStudent(studentId)).thenReturn(List.of(S1, overlapping));

		assertThat(service(on(2026, 11, 15)).semestersOf(studentId)).extracting(SemesterDto::isCurrent)
			.containsExactly(false, true);
	}

	@Test
	void requireEnrolledReturnsTheSemester() {
		when(repository.findSemesterForStudent(S1.getId(), studentId)).thenReturn(Optional.of(S1));

		assertThat(service(on(2026, 11, 15)).requireEnrolled(S1.getId(), studentId)).isSameAs(S1);
	}

	@Test
	void requireEnrolledGives404WhenNotEnrolledOrUnknown() {
		UUID other = UUID.randomUUID();
		when(repository.findSemesterForStudent(other, studentId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service(on(2026, 11, 15)).requireEnrolled(other, studentId))
			.isInstanceOf(NotFoundException.class);
	}

	private SemesterQueryService service(Clock clock) {
		return new SemesterQueryService(repository, clock);
	}

	private static Clock on(int year, int month, int day) {
		return Clock.fixed(Instant.parse("%04d-%02d-%02dT10:00:00Z".formatted(year, month, day)),
				TimeConfig.PARIS_ZONE);
	}

	private static Semester semester(String code, LocalDate start, LocalDate end) {
		Semester semester = new Semester(1L, YEAR, code, "Semestre " + code, start, end, "INFO");
		ReflectionTestUtils.setField(semester, "id", UUID.randomUUID());
		return semester;
	}

}
