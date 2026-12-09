package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Formule de moyenne affichée sur la fiche module, en français ({@link Locale#FRANCE}, virgule décimale).
 * <ul>
 * <li>plusieurs notes : {@code (18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20} ;</li>
 * <li>une seule note : {@code 14,50 × 1 ÷ 1 = 14,50/20} (pas de parenthèses) ;</li>
 * <li>les notes (ramenées sur 20), coefficients et Σ coef entiers s'écrivent sans décimale ({@code 18}), les
 * autres avec 2 décimales ({@code 14,50}) ; la moyenne finale a toujours 2 décimales.</li>
 * </ul>
 * Sans état : un {@link NumberFormat} (non thread-safe) est créé à chaque appel.
 */
public class FormulaFormatter {

	/** Si la moyenne officielle ScoDoc diffère du calcul local. */
	public static final String OFFICIAL = "Moyenne officielle ScoDoc";

	/** Aucune note comptée et pas de moyenne officielle. */
	public static final String NO_GRADE = "Aucune note comptée";

	/** Pas de moyenne officielle d'UE publiée : rien à expliquer (une moyenne d'UE n'est jamais recalculée à la main). */
	public static final String UE_NO_AVERAGE = "Aucune moyenne d'UE publiée";

	/** Ex. "(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20" (virgule décimale, 2 décimales). */
	public String weightedFormula(List<CalcGrade> counted, BigDecimal average) {
		if (counted.isEmpty() || average == null) {
			return NO_GRADE;
		}
		String terms = counted.stream()
				.map(g -> number(g.scoreOutOf20()) + " × " + number(g.coefficient()))
				.collect(Collectors.joining(" + "));
		if (counted.size() > 1) {
			terms = "(" + terms + ")";
		}
		BigDecimal sumOfCoefs = counted.stream().map(CalcGrade::coefficient).reduce(BigDecimal.ZERO, BigDecimal::add);
		return terms + " ÷ " + number(sumOfCoefs) + " = " + twoDecimals(average) + "/20";
	}

	/**
	 * Formule à afficher : celle du calcul local, sauf si ScoDoc publie une moyenne officielle différente (ou
	 * qu'il n'y a pas de calcul local), auquel cas {@link #OFFICIAL}.
	 */
	public String displayedFormula(BigDecimal official, ModuleAverage local) {
		if (official != null && (local.average() == null || official.compareTo(local.average()) != 0)) {
			return OFFICIAL;
		}
		return local.weightedFormula();
	}

	/**
	 * Formule d'UE, comme les maquettes du front : {@code 188,40 points ÷ 20 coefficients = 9,42/20}, où « points » =
	 * Σ (moyenne du module dans l'UE × coefficient dans l'UE) et « coefficients » = Σ des coefficients de ces mêmes
	 * modules (ceux qui ont une moyenne). Renvoie :
	 * <ul>
	 * <li>{@link #UE_NO_AVERAGE} si ScoDoc n'a publié aucune moyenne d'UE ({@code official} null) ;</li>
	 * <li>{@link #OFFICIAL} si la somme pondérée ne retrouve pas la moyenne officielle (arrondie à 2 décimales) :
	 * moyennes de modules incomplètes ou approximatives, la moyenne officielle l'emporte ;</li>
	 * <li>la formule détaillée sinon. « point » et « coefficient » prennent le pluriel à partir de 2.</li>
	 * </ul>
	 *
	 * @param official moyenne officielle de l'UE, null si non publiée
	 * @param points Σ (moyenne × coefficient) des modules qui ont une moyenne
	 * @param coefficients Σ coefficients de ces modules
	 */
	public String ueFormula(BigDecimal official, BigDecimal points, BigDecimal coefficients) {
		if (official == null) {
			return UE_NO_AVERAGE;
		}
		if (coefficients.signum() == 0
				|| points.divide(coefficients, GradeCalculator.MC).setScale(GradeCalculator.SCALE, RoundingMode.HALF_UP)
					.compareTo(official) != 0) {
			return OFFICIAL;
		}
		return number(points) + plural(points, " point") + " ÷ " + number(coefficients) + plural(coefficients, " coefficient")
				+ " = " + twoDecimals(official) + "/20";
	}

	private static String plural(BigDecimal value, String word) {
		return value.compareTo(BigDecimal.TWO) >= 0 ? word + "s" : word;
	}

	/** Entier → sans décimale ({@code 18}) ; sinon 2 décimales HALF_UP ({@code 14,50}). */
	static String number(BigDecimal value) {
		BigDecimal rounded = value.setScale(GradeCalculator.SCALE, RoundingMode.HALF_UP);
		if (rounded.stripTrailingZeros().scale() <= 0) {
			return format(rounded, 0);
		}
		return format(rounded, GradeCalculator.SCALE);
	}

	/** Toujours 2 décimales : {@code 9,40}. */
	static String twoDecimals(BigDecimal value) {
		return format(value, GradeCalculator.SCALE);
	}

	private static String format(BigDecimal value, int decimals) {
		DecimalFormat format = new DecimalFormat("0", DecimalFormatSymbols.getInstance(Locale.FRANCE));
		format.setGroupingUsed(false);
		format.setMinimumFractionDigits(decimals);
		format.setMaximumFractionDigits(decimals);
		format.setRoundingMode(RoundingMode.HALF_UP);
		return format.format(value);
	}
}
