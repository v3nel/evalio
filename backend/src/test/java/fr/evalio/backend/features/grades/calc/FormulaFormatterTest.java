package fr.evalio.backend.features.grades.calc;

import static fr.evalio.backend.features.grades.GradeStatus.ABS;
import static fr.evalio.backend.features.grades.GradeStatus.ATT;
import static fr.evalio.backend.features.grades.GradeStatus.NOTE;
import static fr.evalio.backend.features.grades.calc.GradeCalculatorTest.bd;
import static fr.evalio.backend.features.grades.calc.GradeCalculatorTest.note;
import static fr.evalio.backend.features.grades.calc.GradeCalculatorTest.other;
import static fr.evalio.backend.features.grades.calc.GradeCalculatorTest.r103;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Formules affichées, comparées à {@code weightedFormula} des modules de {@code frontend/src/api/mock/data.ts}. */
class FormulaFormatterTest {

	private final FormulaFormatter formatter = new FormulaFormatter();
	private final GradeCalculator calculator = new GradeCalculator(formatter);

	/** Modules des mocks dont la formule suit exactement la règle documentée. */
	static Stream<Arguments> frontMockFormulas() {
		return Stream.of(
				Arguments.of("R1.03", r103(), "(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20"),
				Arguments.of("R1.05", List.of(note("14.5", "1", "2026-11-17")), "14,50 × 1 ÷ 1 = 14,50/20"),
				Arguments.of("SAÉ1.01", List.of(note("14.25", "1", "2026-11-14")), "14,25 × 1 ÷ 1 = 14,25/20"),
				Arguments.of("SAÉ1.03", List.of(note("8.5", "1", "2026-11-08"), other(ATT, "1", null)),
						"8,50 × 1 ÷ 1 = 8,50/20"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("frontMockFormulas")
	void formatsLikeFrontMocks(String module, List<CalcGrade> grades, String mockFormula) {
		ModuleAverage local = calculator.moduleAverage(grades);

		assertThat(local.weightedFormula()).as(module).isEqualTo(mockFormula);
		assertThat(formatter.displayedFormula(null, local)).as(module).isEqualTo(mockFormula);
	}

	/**
	 * ÉCART MOCK : règle documentée (VEN-285) « les nombres entiers de la formule s'écrivent sans décimale (18, pas
	 * 18,00) », alors que {@code data.ts} écrit {@code 10,00 × 1} et {@code 12,00 × 1} pour une note unique entière.
	 * On suit la règle ; la colonne « mock » garde la chaîne du front pour mémoire.
	 */
	static Stream<Arguments> wholeSingleScoreDeviations() {
		return Stream.of(
				Arguments.of("R1.04", note("10", "1", "2026-11-03"), "10 × 1 ÷ 1 = 10,00/20", "10,00 × 1 ÷ 1 = 10,00/20"),
				Arguments.of("R1.10", note("12", "1", "2026-10-28"), "12 × 1 ÷ 1 = 12,00/20", "12,00 × 1 ÷ 1 = 12,00/20"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("wholeSingleScoreDeviations")
	void wholeScoresHaveNoDecimalsEvenWhenAlone(String module, CalcGrade grade, String expected, String mock) {
		String formula = calculator.moduleAverage(List.of(grade)).weightedFormula();

		assertThat(formula).as(module).isEqualTo(expected).isNotEqualTo(mock);
	}

	/**
	 * ÉCART MOCK : quand la moyenne affichée vient de ScoDoc, le back affiche {@link FormulaFormatter#OFFICIAL}
	 * (texte imposé par l'issue) ; les mocks affichent « Moyenne indicative… ».
	 */
	@Test
	void officialAverageReplacesTheFormulaWhenItDiffers() {
		// R1.01 : 15 en local, 14.2 officiel ; mock : « Moyenne indicative à partir des notes publiées »
		ModuleAverage r101 = calculator.moduleAverage(List.of(note("15", "2", "2026-11-19")));
		assertThat(r101.weightedFormula()).isEqualTo("15 × 2 ÷ 2 = 15,00/20");
		assertThat(formatter.displayedFormula(bd("14.2"), r101)).isEqualTo(FormulaFormatter.OFFICIAL);

		// R1.02 (et R1.06 à R1.09) : aucune évaluation, 13.8 officiel ; mock : « Moyenne indicative »
		ModuleAverage r102 = calculator.moduleAverage(List.of());
		assertThat(r102.weightedFormula()).isEqualTo(FormulaFormatter.NO_GRADE);
		assertThat(formatter.displayedFormula(bd("13.8"), r102)).isEqualTo(FormulaFormatter.OFFICIAL);
	}

	@Test
	void officialAverageEqualToLocalKeepsTheFormula() {
		ModuleAverage r103 = calculator.moduleAverage(r103());

		assertThat(formatter.displayedFormula(bd("9.4"), r103)).isEqualTo("(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20");
	}

	@Test
	void showsScoresOutOf20AndDecimalCoefficients() {
		CalcGrade outOf10 = new CalcGrade(NOTE, bd("7"), bd("10"), bd("0.5"), null);
		CalcGrade outOf15 = new CalcGrade(NOTE, bd("10"), bd("15"), bd("1.5"), null);

		// 7/10 → 14 ; 10/15 → 13,333… affiché 13,33 ; (14 × 0,5 + 13,333… × 1,5) / 2 = 13,50
		assertThat(calculator.moduleAverage(List.of(outOf10, outOf15)).weightedFormula())
				.isEqualTo("(14 × 0,50 + 13,33 × 1,50) ÷ 2 = 13,50/20");
	}

	@Test
	void absIsWrittenAsZero() {
		CalcGrade abs = new CalcGrade(ABS, null, null, bd("2"), null);

		assertThat(formatter.weightedFormula(List.of(abs), bd("0"))).isEqualTo("0 × 2 ÷ 2 = 0,00/20");
	}

	@Test
	void noCountedGradeOrNoAverage() {
		assertThat(formatter.weightedFormula(List.of(), null)).isEqualTo(FormulaFormatter.NO_GRADE);
		assertThat(formatter.weightedFormula(List.of(note("12", "0", null)), null)).isEqualTo(FormulaFormatter.NO_GRADE);
	}

	@Test
	void ignoresJvmDefaultLocaleAndGrouping() {
		Locale previous = Locale.getDefault();
		try {
			Locale.setDefault(Locale.US);
			assertThat(FormulaFormatter.number(new BigDecimal("1234.5"))).isEqualTo("1234,50");
			assertThat(FormulaFormatter.number(new BigDecimal("18.00"))).isEqualTo("18");
			assertThat(FormulaFormatter.number(new BigDecimal("9.996"))).isEqualTo("10");
			assertThat(FormulaFormatter.twoDecimals(new BigDecimal("9.4"))).isEqualTo("9,40");
		}
		finally {
			Locale.setDefault(previous);
		}
	}

	// --- formule d'UE (issue 22) --------------------------------------------------------------------------------

	@Test
	void ueFormulaMatchesFrontMockOfUe13() {
		// Mock UE1.3 : 188,40 points ÷ 20 coefficients = 9,42/20.
		assertThat(formatter.ueFormula(bd("9.42"), bd("188.40"), bd("20")))
				.isEqualTo("188,40 points ÷ 20 coefficients = 9,42/20");
	}

	@Test
	void ueFormulaHasNoPluralBelowTwo() {
		assertThat(formatter.ueFormula(bd("1.50"), bd("1.50"), bd("1"))).isEqualTo("1,50 point ÷ 1 coefficient = 1,50/20");
	}

	@Test
	void ueFormulaRoundsHalfUpLikeTheAverage() {
		// 146,70 ÷ 12 = 12,225 : arrondi HALF_UP à 12,23.
		assertThat(formatter.ueFormula(bd("12.23"), bd("146.70"), bd("12")))
				.isEqualTo("146,70 points ÷ 12 coefficients = 12,23/20");
	}

	@Test
	void ueFormulaFallsBackToOfficialWhenTheSumDoesNotMatch() {
		assertThat(formatter.ueFormula(bd("8.00"), bd("33.40"), bd("3"))).isEqualTo(FormulaFormatter.OFFICIAL);
		// Aucun module avec moyenne : rien à détailler.
		assertThat(formatter.ueFormula(bd("8.00"), BigDecimal.ZERO, BigDecimal.ZERO)).isEqualTo(FormulaFormatter.OFFICIAL);
	}

	@Test
	void ueFormulaWithoutOfficialAverage() {
		assertThat(formatter.ueFormula(null, bd("188.40"), bd("20"))).isEqualTo(FormulaFormatter.UE_NO_AVERAGE);
	}

}
