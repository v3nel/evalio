package fr.evalio.backend.features.sync.mock;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import fr.evalio.backend.features.catalog.EvaluationType;
import fr.evalio.backend.features.catalog.ModuleKind;
import fr.evalio.backend.features.grades.AverageScope;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.sync.source.SourceAverage;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceEvaluation;
import fr.evalio.backend.features.sync.source.SourceGrade;
import fr.evalio.backend.features.sync.source.SourceModule;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import fr.evalio.backend.features.sync.source.SourceUe;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockGradesSourceTest {

	private final MockGradesSource source = new MockGradesSource(new MockEnvironment());

	@Test
	void coversAllStatusesAndTwoStudents() {
		List<SourceSemester> semesters = source.currentSemesters();
		assertThat(semesters).hasSizeGreaterThanOrEqualTo(2);

		Set<SourceStudent> students = semesters.stream()
			.flatMap(semester -> source.students(semester).stream())
			.collect(Collectors.toSet());
		assertThat(students).hasSizeGreaterThanOrEqualTo(2);

		Set<GradeStatus> statuses = EnumSet.noneOf(GradeStatus.class);
		for (SourceSemester semester : semesters) {
			for (SourceStudent student : source.students(semester)) {
				source.bulletin(semester, student).grades().forEach(grade -> statuses.add(grade.status()));
			}
		}
		assertThat(statuses).contains(GradeStatus.NOTE, GradeStatus.ABS, GradeStatus.ABJ, GradeStatus.ATT);
		assertThat(statuses).containsExactlyInAnyOrder(GradeStatus.values());
	}

	@Test
	void copiesFrontMockForCamille() {
		SourceSemester s1 = semester("S1");
		assertThat(s1.academicYear()).isEqualTo("2026-2027");
		assertThat(s1.startDate()).hasToString("2026-09-01");
		assertThat(s1.endDate()).hasToString("2027-01-31");
		assertThat(semester("S2").startDate()).hasToString("2027-02-01");

		SourceStudent camille = student(s1, "Camille");
		assertThat(camille.lastName()).isEqualTo("Martin");
		assertThat(camille.nip()).isEqualTo("22408751");

		SourceProgramme programme = source.programme(s1);
		assertThat(programme.ues()).extracting(SourceUe::code)
			.containsExactly("UE1.1", "UE1.2", "UE1.3", "UE1.4", "UE1.5", "UE1.6");
		assertThat(programme.modules()).hasSize(12);
		SourceModule r103 = module(programme, "R1.03");
		assertThat(r103.coefficientByUeCode()).containsOnlyKeys("UE1.3", "UE1.6");
		assertThat(r103.coefficientByUeCode().get("UE1.3")).isEqualByComparingTo("6");
		assertThat(module(programme, "SAÉ1.03").kind()).isEqualTo(ModuleKind.SAE);

		SourceBulletin bulletin = source.bulletin(s1, camille);
		Map<String, GradeStatus> r103Statuses = programme.evaluations()
			.stream()
			.filter(evaluation -> evaluation.moduleCode().equals("R1.03"))
			.collect(Collectors.toMap(SourceEvaluation::title, evaluation -> grade(bulletin, evaluation).status()));
		assertThat(r103Statuses).containsExactlyInAnyOrderEntriesOf(Map.of(
				"Représentation des données", GradeStatus.NOTE,
				"Architecture et processeur", GradeStatus.NOTE,
				"Logique combinatoire", GradeStatus.NOTE,
				"Assembleur : prise en main", GradeStatus.ABS,
				"Organisation de la mémoire", GradeStatus.ABJ,
				"Synthèse du semestre", GradeStatus.ATT));

		assertThat(average(bulletin, AverageScope.SEMESTER, null, null).value()).isEqualByComparingTo("12.37");
		assertThat(average(bulletin, AverageScope.UE, "UE1.3", null).value()).isEqualByComparingTo("9.42");
		SourceAverage r103Average = average(bulletin, AverageScope.MODULE, null, "R1.03");
		assertThat(r103Average.value()).isEqualByComparingTo("9.4");
		assertThat(r103Average.promoAvg()).isEqualByComparingTo("11.8");
		assertThat(r103Average.promoCount()).isEqualTo(108);
	}

	@Test
	void secondStudentHasDifferentGrades() {
		SourceSemester s1 = semester("S1");
		Map<Long, SourceGrade> camille = byEvaluation(source.bulletin(s1, student(s1, "Camille")));
		Map<Long, SourceGrade> lucas = byEvaluation(source.bulletin(s1, student(s1, "Lucas")));

		assertThat(lucas.keySet()).isEqualTo(camille.keySet());
		long different = camille.keySet().stream().filter(id -> !sameGrade(camille.get(id), lucas.get(id))).count();
		assertThat(different).isGreaterThan(camille.size() / 2);
	}

	@Test
	void thirdStudentIsExemptFromAnUe() {
		SourceSemester s1 = semester("S1");
		SourceProgramme programme = source.programme(s1);
		SourceBulletin sacha = source.bulletin(s1, student(s1, "Sacha"));

		List<SourceEvaluation> ue14Evaluations = programme.evaluations()
			.stream()
			.filter(evaluation -> evaluation.weightByUeCode().containsKey("UE1.4"))
			.toList();
		assertThat(ue14Evaluations).isNotEmpty()
			.allSatisfy(evaluation -> assertThat(grade(sacha, evaluation).status()).isEqualTo(GradeStatus.DISP));
		assertThat(sacha.averages()).noneMatch(average -> "UE1.4".equals(average.ueCode()));
		assertThat(source.students(semester("S2"))).extracting(SourceStudent::firstName).doesNotContain("Sacha");
	}

	@Test
	void unpublishedBulletinExposesNothing() {
		SourceSemester s2 = semester("S2");
		SourceBulletin lucas = source.bulletin(s2, student(s2, "Lucas"));
		assertThat(lucas.published()).isFalse();
		assertThat(lucas.grades()).isEmpty();
		assertThat(lucas.averages()).isEmpty();

		SourceBulletin camille = source.bulletin(s2, student(s2, "Camille"));
		assertThat(camille.published()).isTrue();
		assertThat(camille.grades()).isNotEmpty().allMatch(grade -> grade.status() == GradeStatus.ATT);
	}

	@Test
	void dataIsInternallyConsistent() {
		Set<EvaluationType> types = EnumSet.noneOf(EvaluationType.class);
		for (SourceSemester semester : source.currentSemesters()) {
			SourceProgramme programme = source.programme(semester);
			Set<String> ueCodes = programme.ues().stream().map(SourceUe::code).collect(Collectors.toSet());
			Map<String, SourceModule> modules = programme.modules()
				.stream()
				.collect(Collectors.toMap(SourceModule::code, Function.identity()));
			Map<Long, SourceEvaluation> evaluations = programme.evaluations()
				.stream()
				.collect(Collectors.toMap(SourceEvaluation::externalId, Function.identity()));

			assertThat(programme.modules()).allSatisfy(module -> assertThat(ueCodes)
				.containsAll(module.coefficientByUeCode().keySet()));
			assertThat(programme.evaluations()).allSatisfy(evaluation -> {
				types.add(evaluation.type());
				assertThat(modules).containsKey(evaluation.moduleCode());
				assertThat(modules.get(evaluation.moduleCode()).coefficientByUeCode())
					.containsOnlyKeys(evaluation.weightByUeCode().keySet());
				if (evaluation.date() != null) {
					assertThat(evaluation.date()).isBetween(semester.startDate(), semester.endDate());
				}
			});

			for (SourceStudent student : source.students(semester)) {
				SourceBulletin bulletin = source.bulletin(semester, student);
				assertThat(bulletin.grades()).allSatisfy(grade -> {
					assertThat(evaluations).containsKey(grade.evaluationExternalId());
					if (grade.score() != null) {
						assertThat(grade.score()).isBetween(BigDecimal.ZERO, grade.maxScore());
					}
				});
				assertThat(bulletin.averages()).allSatisfy(average -> {
					if (average.ueCode() != null) {
						assertThat(ueCodes).contains(average.ueCode());
					}
					if (average.moduleCode() != null) {
						assertThat(modules).containsKey(average.moduleCode());
					}
				});
			}
		}
		assertThat(types).containsExactlyInAnyOrder(EvaluationType.values());
	}

	@Test
	void rejectsUnknownSemesterOrStudent() {
		SourceSemester s1 = semester("S1");
		SourceSemester unknown = new SourceSemester(1L, "S9", "Semestre 9", "2026-2027", s1.startDate(), s1.endDate(), "INFO");
		assertThatThrownBy(() -> source.programme(unknown)).isInstanceOf(IllegalArgumentException.class);

		SourceSemester s2 = semester("S2");
		SourceStudent sacha = student(s1, "Sacha");
		assertThatThrownBy(() -> source.bulletin(s2, sacha)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining("Sacha");
	}

	@Test
	void refusesProdProfile() {
		MockEnvironment prod = new MockEnvironment();
		prod.setActiveProfiles("prod");
		assertThatThrownBy(() -> new MockGradesSource(prod)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void studentToStringHidesPersonalData() {
		SourceStudent camille = student(semester("S1"), "Camille");
		assertThat(camille.toString()).doesNotContain("Camille", "Martin", camille.nip(), camille.email());
	}

	private SourceSemester semester(String code) {
		return source.currentSemesters()
			.stream()
			.filter(semester -> semester.code().equals(code))
			.findFirst()
			.orElseThrow();
	}

	private SourceStudent student(SourceSemester semester, String firstName) {
		return source.students(semester)
			.stream()
			.filter(student -> student.firstName().equals(firstName))
			.findFirst()
			.orElseThrow();
	}

	private static SourceModule module(SourceProgramme programme, String code) {
		return programme.modules().stream().filter(module -> module.code().equals(code)).findFirst().orElseThrow();
	}

	private static SourceGrade grade(SourceBulletin bulletin, SourceEvaluation evaluation) {
		return byEvaluation(bulletin).get(evaluation.externalId());
	}

	private static Map<Long, SourceGrade> byEvaluation(SourceBulletin bulletin) {
		return bulletin.grades()
			.stream()
			.collect(Collectors.toMap(SourceGrade::evaluationExternalId, Function.identity()));
	}

	private static SourceAverage average(SourceBulletin bulletin, AverageScope scope, String ueCode, String moduleCode) {
		return bulletin.averages()
			.stream()
			.filter(average -> average.scope() == scope)
			.filter(average -> Objects.equals(average.ueCode(), ueCode))
			.filter(average -> Objects.equals(average.moduleCode(), moduleCode))
			.findFirst()
			.orElseThrow();
	}

	private static boolean sameGrade(SourceGrade a, SourceGrade b) {
		return a.status() == b.status()
				&& (a.score() == null ? b.score() == null : b.score() != null && a.score().compareTo(b.score()) == 0);
	}

}
