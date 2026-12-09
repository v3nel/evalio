package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import fr.evalio.backend.features.catalog.ModuleKind;
import fr.evalio.backend.features.grades.AverageScope;
import fr.evalio.backend.features.grades.GradeStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Les records du domaine sont immuables et refusent les combinaisons que la base refuserait. */
class SourceRecordsTest {

	private static final BigDecimal TWENTY = BigDecimal.valueOf(20);

	@Test
	void recordsAreImmutableCopies() {
		Map<String, BigDecimal> coefficients = new HashMap<>(Map.of("UE1.1", BigDecimal.ONE));
		SourceModule module = new SourceModule(1, "R1.01", "Initiation", ModuleKind.RESSOURCE, coefficients, 1);
		coefficients.put("UE1.2", BigDecimal.TEN);
		assertThat(module.coefficientByUeCode()).containsOnlyKeys("UE1.1");

		List<SourceGrade> grades = new ArrayList<>(List.of(new SourceGrade(1, GradeStatus.ATT, null, TWENTY)));
		SourceBulletin bulletin = new SourceBulletin(true, grades, List.of());
		grades.clear();
		assertThat(bulletin.grades()).hasSize(1);
		assertThatThrownBy(() -> bulletin.grades().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void gradeScoreFollowsStatus() {
		assertThatCode(() -> new SourceGrade(1, GradeStatus.NOTE, BigDecimal.TEN, TWENTY)).doesNotThrowAnyException();
		assertThatCode(() -> new SourceGrade(1, GradeStatus.ABS, BigDecimal.ZERO, TWENTY)).doesNotThrowAnyException();
		assertThatCode(() -> new SourceGrade(1, GradeStatus.ABS, null, TWENTY)).doesNotThrowAnyException();
		assertThatThrownBy(() -> new SourceGrade(1, GradeStatus.NOTE, null, TWENTY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceGrade(1, GradeStatus.ABJ, BigDecimal.TEN, TWENTY))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void averageCodesFollowScope() {
		assertThatCode(() -> new SourceAverage(AverageScope.SEMESTER, null, null, BigDecimal.TEN, null, null, null))
			.doesNotThrowAnyException();
		assertThatCode(() -> new SourceAverage(AverageScope.MODULE_IN_UE, "UE1.1", "R1.01", BigDecimal.TEN, null, null, null))
			.doesNotThrowAnyException();
		assertThatThrownBy(() -> new SourceAverage(AverageScope.UE, null, null, BigDecimal.TEN, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceAverage(AverageScope.SEMESTER, "UE1.1", null, BigDecimal.TEN, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceAverage(AverageScope.MODULE, "UE1.1", "R1.01", BigDecimal.TEN, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void averageRankAndPromoCountMustBePlausible() {
		assertThatCode(() -> new SourceAverage(AverageScope.SEMESTER, null, null, BigDecimal.TEN, BigDecimal.ONE, 0, 1))
			.doesNotThrowAnyException();
		assertThatThrownBy(() -> new SourceAverage(AverageScope.SEMESTER, null, null, BigDecimal.TEN, null, -1, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceAverage(AverageScope.SEMESTER, null, null, BigDecimal.TEN, null, null, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void semesterMustStartBeforeItEnds() {
		LocalDate day = LocalDate.of(2026, 9, 1);
		assertThatThrownBy(() -> new SourceSemester(1, "S1", "Semestre 1", "2026-2027", day, day, "INFO"))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
