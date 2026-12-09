package fr.evalio.backend.features.grades.calc;

import static fr.evalio.backend.features.grades.GradeStatus.ABJ;
import static fr.evalio.backend.features.grades.GradeStatus.ABS;
import static fr.evalio.backend.features.grades.GradeStatus.ATT;
import static fr.evalio.backend.features.grades.GradeStatus.DISP;
import static fr.evalio.backend.features.grades.GradeStatus.NOTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import fr.evalio.backend.features.grades.GradeStatus;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests purs (ni Spring ni base) des règles de calcul. Les jeux de données reprennent
 * {@code frontend/src/api/mock/data.ts} ; les écarts entre les mocks et les règles documentées sont signalés par
 * « ÉCART MOCK ».
 */
class GradeCalculatorTest {

	private final GradeCalculator calculator = new GradeCalculator();

	static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}

	static LocalDate d(String iso) {
		return LocalDate.parse(iso);
	}

	static CalcGrade note(String score, String coef, String date) {
		return new CalcGrade(NOTE, bd(score), bd("20"), bd(coef), date == null ? null : d(date));
	}

	static CalcGrade other(GradeStatus status, String coef, String date) {
		return new CalcGrade(status, status == ABS ? bd("0") : null, bd("20"), bd(coef),
				date == null ? null : d(date));
	}

	/** Évaluations de R1.03 dans {@code data.ts} (r103Evals). */
	static List<CalcGrade> r103() {
		return List.of(
				note("18", "1", "2026-11-20"),
				note("11", "1", "2026-11-12"),
				note("9", "2", "2026-11-05"),
				other(ABS, "1", "2026-10-22"),
				other(ABJ, "1", null),
				other(ATT, "3", null));
	}

	/**
	 * Un module par ligne, dans l'ordre de {@code modules} de {@code data.ts} : code, notes, moyenne locale
	 * attendue, moyenne officielle ScoDoc supposée (null si le mock est cohérent avec le calcul local), moyenne
	 * affichée par le mock, compteurs (comptées, total, ABS).
	 */
	static Stream<Arguments> frontMocks() {
		return Stream.of(
				// ÉCART MOCK : une seule note 15 (coef 2) → 15,00 en local, mais le mock affiche 14.2 avec la formule
				// « Moyenne indicative à partir des notes publiées ». 14.2 ne peut venir que de ScoDoc (officielle).
				Arguments.of("R1.01", List.of(note("15", "2", "2026-11-19")), bd("15.00"), bd("14.2"), bd("14.2"), 1, 1, 0),
				Arguments.of("R1.03", r103(), bd("9.40"), null, bd("9.4"), 4, 6, 1),
				Arguments.of("R1.04", List.of(note("10", "1", "2026-11-03")), bd("10.00"), null, bd("10"), 1, 1, 0),
				Arguments.of("R1.05", List.of(note("14.5", "1", "2026-11-17")), bd("14.50"), null, bd("14.5"), 1, 1, 0),
				Arguments.of("R1.10", List.of(note("12", "1", "2026-10-28")), bd("12.00"), null, bd("12"), 1, 1, 0),
				Arguments.of("SAÉ1.01", List.of(note("14.25", "1", "2026-11-14")), bd("14.25"), null, bd("14.25"), 1, 1, 0),
				Arguments.of("SAÉ1.03", List.of(note("8.5", "1", "2026-11-08"), other(ATT, "1", null)),
						bd("8.50"), null, bd("8.5"), 1, 2, 0),
				// Modules sans évaluation dans le mock : rien n'est compté localement (null), la moyenne affichée est
				// forcément l'officielle ScoDoc.
				Arguments.of("R1.02", List.of(), null, bd("13.8"), bd("13.8"), 0, 0, 0),
				Arguments.of("R1.06", List.of(), null, bd("11.2"), bd("11.2"), 0, 0, 0),
				Arguments.of("R1.07", List.of(), null, bd("12.4"), bd("12.4"), 0, 0, 0),
				Arguments.of("R1.08", List.of(), null, bd("12.8"), bd("12.8"), 0, 0, 0),
				Arguments.of("R1.09", List.of(), null, bd("13.2"), bd("13.2"), 0, 0, 0));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("frontMocks")
	void matchesFrontMocks(String module, List<CalcGrade> grades, BigDecimal expected, BigDecimal official,
			BigDecimal mockAverage, int counted, int total, int absences) {
		ModuleAverage result = calculator.moduleAverage(grades);

		if (expected == null) {
			assertThat(result.average()).as(module).isNull();
		}
		else {
			assertThat(result.average()).as(module).isEqualByComparingTo(expected);
		}
		assertThat(result.countedEvaluations()).as(module).isEqualTo(counted);
		assertThat(result.totalEvaluations()).as(module).isEqualTo(total);
		assertThat(result.absencesAsZero()).as(module).isEqualTo(absences);
		assertThat(calculator.preferOfficial(official, result.average())).as(module)
				.isEqualByComparingTo(mockAverage);
	}

	@Test
	void r103GivesSameAverageAndFormulaAsFrontMock() {
		ModuleAverage result = calculator.moduleAverage(r103());

		assertThat(result.average()).isEqualByComparingTo("9.40");
		assertThat(result.weightedFormula()).isEqualTo("(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20");
	}

	@Test
	void allAbjGivesNull() {
		ModuleAverage result = calculator.moduleAverage(List.of(other(ABJ, "1", null), other(ABJ, "2", null)));

		assertThat(result.average()).isNull();
		assertThat(result.countedEvaluations()).isZero();
		assertThat(result.totalEvaluations()).isEqualTo(2);
		assertThat(result.weightedFormula()).isEqualTo(FormulaFormatter.NO_GRADE);
	}

	@Test
	void zeroCoefficientsGiveNull() {
		ModuleAverage result = calculator.moduleAverage(List.of(note("15", "0", null), other(ABS, "0", null)));

		assertThat(result.average()).isNull();
		assertThat(result.countedEvaluations()).isEqualTo(2);
		assertThat(result.absencesAsZero()).isEqualTo(1);
	}

	@Test
	void gradeOutOf10IsScaledTo20() {
		CalcGrade outOf10 = new CalcGrade(NOTE, bd("7"), bd("10"), bd("1"), null);

		assertThat(calculator.moduleAverage(List.of(outOf10)).average()).isEqualByComparingTo("14.00");
		// 7/10 → 14/20 et 10/20 avec des coefficients 1 et 3 : (14 + 30) / 4 = 11
		assertThat(calculator.moduleAverage(List.of(outOf10, note("10", "3", null))).average())
				.isEqualByComparingTo("11.00");
	}

	@Test
	void roundsHalfUp() {
		// (10,01 + 10,00) / 2 = 10,005 → 10,01 en HALF_UP (HALF_EVEN donnerait 10,00)
		assertThat(calculator.moduleAverage(List.of(note("10.01", "1", null), note("10", "1", null))).average())
				.isEqualByComparingTo("10.01");
		// (12,345 sur 20 via 24,69/40) → 12,345 → 12,35
		CalcGrade outOf40 = new CalcGrade(NOTE, bd("24.69"), bd("40"), bd("1"), null);
		assertThat(calculator.moduleAverage(List.of(outOf40)).average()).isEqualByComparingTo("12.35");
	}

	@Test
	void roundsOnlyAtTheEnd() {
		// 25,01/50 → 10,004/20 (deux fois) et 50,035/100 → 10,007/20 : (10,004 + 10,004 + 10,007) / 3 = 10,005 → 10,01.
		// Arrondir chaque note avant la moyenne donnerait (10,00 + 10,00 + 10,01) / 3 = 10,003… → 10,00.
		CalcGrade a = new CalcGrade(NOTE, bd("25.01"), bd("50"), bd("1"), null);
		CalcGrade b = new CalcGrade(NOTE, bd("50.035"), bd("100"), bd("1"), null);

		assertThat(calculator.moduleAverage(List.of(a, a, b)).average()).isEqualByComparingTo("10.01").hasScaleOf(2);
	}

	@Test
	void absCountsAsZero() {
		ModuleAverage result = calculator.moduleAverage(List.of(note("16", "1", null), other(ABS, "1", null)));

		assertThat(result.average()).isEqualByComparingTo("8.00");
		assertThat(result.absencesAsZero()).isEqualTo(1);
		assertThat(result.countedEvaluations()).isEqualTo(2);
		assertThat(result.weightedFormula()).isEqualTo("(16 × 1 + 0 × 1) ÷ 2 = 8,00/20");
	}

	@Test
	void absWithoutScoreStillCountsAsZero() {
		CalcGrade abs = new CalcGrade(ABS, null, null, bd("1"), null);

		assertThat(calculator.moduleAverage(List.of(note("12", "1", null), abs)).average())
				.isEqualByComparingTo("6.00");
	}

	@Test
	void abjAttAndDispAreExcluded() {
		ModuleAverage result = calculator.moduleAverage(List.of(note("12", "1", null), other(ABJ, "5", null),
				other(ATT, "5", null), other(DISP, "5", null)));

		assertThat(result.average()).isEqualByComparingTo("12.00");
		assertThat(result.countedEvaluations()).isEqualTo(1);
		assertThat(result.totalEvaluations()).isEqualTo(4);
		assertThat(result.absencesAsZero()).isZero();
	}

	@Test
	void emptyModuleGivesNull() {
		ModuleAverage result = calculator.moduleAverage(List.of());

		assertThat(result).isEqualTo(new ModuleAverage(null, 0, 0, 0, FormulaFormatter.NO_GRADE));
	}

	@Test
	void officialAverageWinsOverLocal() {
		assertThat(calculator.preferOfficial(bd("14.2"), bd("15.00"))).isEqualByComparingTo("14.2");
		assertThat(calculator.preferOfficial(null, bd("15.00"))).isEqualByComparingTo("15.00");
		assertThat(calculator.preferOfficial(null, null)).isNull();
	}

	/**
	 * Propriété : pour n'importe quelle liste de notes NOTE (coef &gt; 0), la moyenne est comprise entre la plus
	 * petite et la plus grande note sur 20 (arrondies comme la moyenne).
	 */
	@Test
	void averageOfNotesLiesBetweenMinAndMax() {
		Random random = new Random(285);
		int[] maxScores = { 5, 10, 20, 40, 100 };
		for (int run = 0; run < 1_000; run++) {
			List<CalcGrade> grades = new ArrayList<>();
			int size = 1 + random.nextInt(8);
			for (int i = 0; i < size; i++) {
				int max = maxScores[random.nextInt(maxScores.length)];
				BigDecimal score = BigDecimal.valueOf(random.nextInt(max * 100 + 1), 2);
				BigDecimal coef = BigDecimal.valueOf(1 + random.nextInt(400), 2);
				grades.add(new CalcGrade(NOTE, score, BigDecimal.valueOf(max), coef, null));
			}
			BigDecimal min = grades.stream().map(CalcGrade::scoreOutOf20).min(BigDecimal::compareTo).orElseThrow();
			BigDecimal max = grades.stream().map(CalcGrade::scoreOutOf20).max(BigDecimal::compareTo).orElseThrow();

			BigDecimal average = calculator.moduleAverage(grades).average();

			assertThat(average).as("run %d : %s", run, grades)
					.isBetween(GradeCalculator.round(min), GradeCalculator.round(max));
		}
	}

	@Nested
	class Validation {

		@Test
		void rejectsNegativeCoefficient() {
			assertThatThrownBy(() -> note("10", "-1", null)).isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void rejectsNoteWithoutScore() {
			assertThatThrownBy(() -> new CalcGrade(NOTE, null, bd("20"), bd("1"), null))
					.isInstanceOf(NullPointerException.class);
		}

		@Test
		void rejectsNoteWithoutPositiveMaxScore() {
			assertThatThrownBy(() -> new CalcGrade(NOTE, bd("10"), bd("0"), bd("1"), null))
					.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> new CalcGrade(NOTE, bd("10"), null, bd("1"), null))
					.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void rejectsNegativeModuleWeight() {
			assertThatThrownBy(() -> new WeightedModule(bd("-1"), List.of()))
					.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Nested
	class UeStatusRule {

		/** Mêmes branches que {@code ueStatus()} de {@code frontend/src/lib/grade.ts}. */
		@ParameterizedTest(name = "{0} / complète={1} → {2}")
		@CsvSource(nullValues = "null", value = {
				"null,  true,  en_cours",
				"null,  false, en_cours",
				"0,     true,  non_validee",
				"9.99,  true,  non_validee",
				"9.99,  false, non_validee",
				"10,    true,  validee",
				"10.00, false, en_cours",
				"20,    true,  validee",
				"14.5,  false, en_cours" })
		void sameAsFront(BigDecimal average, boolean complete, UeStatus expected) {
			assertThat(calculator.ueStatus(average, complete)).isEqualTo(expected);
		}

		/**
		 * UE des mocks : moyenne, complétude déduite des évaluations des modules de l'UE (aucune ATT), statut
		 * attendu par la règle, statut affiché par le mock.
		 */
		static Stream<Arguments> frontMockUes() {
			return Stream.of(
					Arguments.of("UE1.1", bd("13.5"), true, UeStatus.validee, UeStatus.validee),
					// ÉCART MOCK : R1.01, R1.06 et R1.07 n'ont aucune évaluation ATT → UE complète → validee ;
					// le mock affiche en_cours.
					Arguments.of("UE1.2", bd("11.2"), true, UeStatus.validee, UeStatus.en_cours),
					Arguments.of("UE1.3", bd("9.42"), false, UeStatus.non_validee, UeStatus.non_validee),
					Arguments.of("UE1.4", bd("14.1"), true, UeStatus.validee, UeStatus.validee),
					Arguments.of("UE1.5", bd("12.8"), true, UeStatus.validee, UeStatus.validee),
					// ÉCART MOCK : R1.03 a encore « Synthèse du semestre » en ATT → UE incomplète → en_cours ;
					// le mock affiche validee.
					Arguments.of("UE1.6", bd("13.2"), false, UeStatus.en_cours, UeStatus.validee));
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("frontMockUes")
		void onFrontMockUes(String ue, BigDecimal average, boolean complete, UeStatus expected, UeStatus mock) {
			assertThat(calculator.ueStatus(average, complete)).as("%s (mock : %s)", ue, mock).isEqualTo(expected);
		}

		@Test
		void completenessFollowsAttGrades() {
			assertThat(calculator.complete(r103())).isFalse();
			assertThat(calculator.complete(List.of(note("8.5", "1", null), other(ABJ, "1", null)))).isTrue();
			assertThat(calculator.complete(List.of())).isTrue();
		}
	}

	@Nested
	class AttentionRule {

		@Test
		void picksUe13OnFrontMocks() {
			List<UeAverage> ues = List.of(
					new UeAverage("ue-1-1", "UE1.1", bd("13.5")),
					new UeAverage("ue-1-2", "UE1.2", bd("11.2")),
					new UeAverage("ue-1-3", "UE1.3", bd("9.42")),
					new UeAverage("ue-1-4", "UE1.4", bd("14.1")),
					new UeAverage("ue-1-5", "UE1.5", bd("12.8")),
					new UeAverage("ue-1-6", "UE1.6", bd("13.2")));

			assertThat(calculator.attention(ues)).hasValueSatisfying(attention -> {
				assertThat(attention.ueId()).isEqualTo("ue-1-3");
				assertThat(attention.ueCode()).isEqualTo("UE1.3");
				assertThat(attention.pointsMissing()).isEqualByComparingTo("0.58");
			});
		}

		@Test
		void picksSmallestPointsMissing() {
			List<UeAverage> ues = List.of(
					new UeAverage("a", "UE1", bd("4")),
					new UeAverage("b", "UE2", bd("8.755")),
					new UeAverage("c", "UE3", null),
					new UeAverage("d", "UE4", bd("7")));

			assertThat(calculator.attention(ues)).hasValueSatisfying(attention -> {
				assertThat(attention.ueId()).isEqualTo("b");
				assertThat(attention.pointsMissing()).isEqualByComparingTo("1.25").hasScaleOf(2);
			});
		}

		@Test
		void firstUeWinsOnTie() {
			List<UeAverage> ues = List.of(new UeAverage("a", "UE1", bd("9")), new UeAverage("b", "UE2", bd("9.00")));

			assertThat(calculator.attention(ues)).map(Attention::ueId).hasValue("a");
		}

		@Test
		void emptyWhenEveryUeIsAtLeast10OrUnknown() {
			assertThat(calculator.attention(List.of(new UeAverage("a", "UE1", bd("10")),
					new UeAverage("b", "UE2", null)))).isEmpty();
			assertThat(calculator.attention(List.of())).isEmpty();
		}
	}

	@Nested
	class Evolution {

		@Test
		void replaysR103Chronologically() {
			List<EvolutionPoint> points = calculator.evolution(List.of(new WeightedModule(bd("6"), r103())));

			assertThat(points).extracting(EvolutionPoint::date)
					.containsExactly(d("2026-10-22"), d("2026-11-05"), d("2026-11-12"), d("2026-11-20"));
			assertThat(points).extracting(EvolutionPoint::average).usingElementComparator(BigDecimal::compareTo)
					.containsExactly(bd("0"), bd("6.00"), bd("7.25"), bd("9.40"));
		}

		@Test
		void weightsModulesAndSkipsModulesWithoutGrade() {
			List<WeightedModule> modules = List.of(
					new WeightedModule(bd("1"), List.of(note("10", "1", "2026-10-01"))),
					new WeightedModule(bd("3"), List.of(note("14", "1", "2026-10-15"), other(ATT, "1", null))),
					new WeightedModule(bd("2"), List.of(other(ABJ, "1", "2026-10-20"))));

			List<EvolutionPoint> points = calculator.evolution(modules);

			// 01/10 : 10 seul ; 15/10 : (10 × 1 + 14 × 3) / 4 = 13 ; 20/10 : l'ABJ ne change rien
			assertThat(points).extracting(EvolutionPoint::average).usingElementComparator(BigDecimal::compareTo)
					.containsExactly(bd("10"), bd("13"), bd("13"));
			assertThat(points.getLast().date()).isEqualTo(d("2026-10-20"));
		}

		@Test
		void datesWithNothingCountedYieldNoPoint() {
			List<WeightedModule> modules = List.of(new WeightedModule(bd("1"),
					List.of(other(ABJ, "1", "2026-10-01"), note("12", "1", "2026-10-05"), note("8", "1", null))));

			assertThat(calculator.evolution(modules)).containsExactly(new EvolutionPoint(d("2026-10-05"), bd("12.00")));
		}

		@Test
		void noGradeGivesNoPoint() {
			assertThat(calculator.evolution(List.of())).isEmpty();
			assertThat(calculator.evolution(List.of(new WeightedModule(bd("0"), List.of(note("12", "1", "2026-10-05"))))))
					.isEmpty();
		}
	}

	@Nested
	class WeightInModule {

		@Test
		void sae103SoutenanceWeighsHalf() {
			// SAÉ1.03 : deux évaluations de coef 1 (dont une ATT) → 0,5 comme dans le mock
			assertThat(calculator.weightInModule(bd("1"), bd("2"))).isEqualByComparingTo("0.5");
		}

		@Test
		void sae101SingleEvaluationWeighsOne() {
			// ÉCART MOCK : SAÉ1.01 n'a qu'une évaluation (coef 1) → 1 ; le mock indique weightInModule 0.5.
			assertThat(calculator.weightInModule(bd("1"), bd("1"))).isEqualByComparingTo("1");
		}

		@Test
		void keepsFourDecimals() {
			assertThat(calculator.weightInModule(bd("1"), bd("3"))).isEqualByComparingTo("0.3333").hasScaleOf(4);
			assertThat(calculator.weightInModule(bd("2"), bd("3"))).isEqualByComparingTo("0.6667");
		}

		@Test
		void zeroOrUnknownSumGivesNull() {
			assertThat(calculator.weightInModule(bd("1"), bd("0"))).isNull();
			assertThat(calculator.weightInModule(bd("1"), null)).isNull();
		}
	}
}
