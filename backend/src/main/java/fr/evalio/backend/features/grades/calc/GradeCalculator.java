package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

import fr.evalio.backend.features.grades.GradeStatus;
import org.springframework.stereotype.Component;

/**
 * Règles de calcul affichées par le front (page {@code /confidentialite} et {@code mock/data.ts}).
 * <ul>
 * <li>NOTE : ramenée sur 20 et pondérée par son coefficient ;</li>
 * <li>ABS (absence injustifiée) : compte 0/20 ;</li>
 * <li>ABJ (absence justifiée), DISP (dispense), ATT (en attente) : exclues du calcul.</li>
 * </ul>
 * Tout est calculé en {@link BigDecimal} pleine précision ({@link MathContext#DECIMAL64}) et arrondi HALF_UP à
 * 2 décimales uniquement sur le résultat. Classe sans état, sans dépendance Spring autre que l'annotation.
 */
@Component
public class GradeCalculator {

	/** Seuil de validation d'une UE (même valeur que {@code VALIDATION_THRESHOLD} du front). */
	public static final BigDecimal THRESHOLD = BigDecimal.TEN;

	static final MathContext MC = MathContext.DECIMAL64;
	static final BigDecimal TWENTY = BigDecimal.valueOf(20);
	static final int SCALE = 2;
	static final int WEIGHT_SCALE = 4;

	private final FormulaFormatter formatter;

	public GradeCalculator() {
		this(new FormulaFormatter());
	}

	public GradeCalculator(FormulaFormatter formatter) {
		this.formatter = Objects.requireNonNull(formatter);
	}

	/**
	 * Σ(note ramenée sur 20 × coef) / Σ(coef), sur les évaluations NOTE et ABS (ABS = 0).
	 * ABJ, ATT et DISP sont exclues. Aucune évaluation comptée (ou Σ coef = 0) → average = null.
	 * Arrondi HALF_UP à 2 décimales, UNIQUEMENT à la fin.
	 */
	public ModuleAverage moduleAverage(List<CalcGrade> grades) {
		List<CalcGrade> counted = grades.stream().filter(CalcGrade::counted).toList();
		int absences = (int) grades.stream().filter(g -> g.status() == GradeStatus.ABS).count();
		BigDecimal raw = rawAverage(counted);
		BigDecimal average = raw == null ? null : round(raw);
		return new ModuleAverage(average, counted.size(), grades.size(), absences,
				formatter.weightedFormula(counted, average));
	}

	/** La moyenne officielle ScoDoc l'emporte toujours ; le calcul local n'est qu'un repli. */
	public BigDecimal preferOfficial(BigDecimal official, BigDecimal local) {
		return official != null ? official : local;
	}

	/**
	 * Même règle que {@code ueStatus()} de {@code frontend/src/lib/grade.ts} : null → en cours ; &lt; 10 → non
	 * validée ; ≥ 10 → validée si l'UE est complète, en cours sinon.
	 */
	public UeStatus ueStatus(BigDecimal average, boolean complete) {
		if (average == null) {
			return UeStatus.en_cours;
		}
		if (average.compareTo(THRESHOLD) < 0) {
			return UeStatus.non_validee;
		}
		return complete ? UeStatus.validee : UeStatus.en_cours;
	}

	/** Une UE est complète quand plus aucune de ses évaluations n'est en attente (ATT). */
	public boolean complete(Collection<CalcGrade> ueGrades) {
		return ueGrades.stream().noneMatch(g -> g.status() == GradeStatus.ATT);
	}

	/**
	 * UE non validée (moyenne &lt; 10) la plus proche du seuil, c'est-à-dire avec le plus petit
	 * {@code pointsMissing = 10 - moyenne}. À égalité, la première de la liste. Vide si toutes les UE sont ≥ 10.
	 */
	public Optional<Attention> attention(List<UeAverage> ues) {
		return ues.stream()
				.filter(ue -> ue.average() != null && ue.average().compareTo(THRESHOLD) < 0)
				.max(Comparator.comparing(UeAverage::average))
				.map(ue -> new Attention(ue.ueId(), ue.ueCode(), round(THRESHOLD.subtract(ue.average()))));
	}

	/**
	 * Rejeu chronologique : à chaque date où au moins une note a été publiée, moyenne générale = moyenne des
	 * moyennes de modules (pleine précision, notes publiées jusqu'à cette date incluse) pondérée par
	 * {@link WeightedModule#weight()}, en ignorant les modules sans note comptée (comme {@code weightedAverage()}
	 * du front). Les notes sans date de publication ne sont pas rejouées. Une date où rien n'est encore compté ne
	 * produit pas de point.
	 */
	public List<EvolutionPoint> evolution(List<WeightedModule> modules) {
		TreeSet<LocalDate> dates = new TreeSet<>();
		modules.forEach(m -> m.grades().stream().map(CalcGrade::publishedOn).filter(Objects::nonNull)
				.forEach(dates::add));
		List<EvolutionPoint> points = new ArrayList<>();
		for (LocalDate date : dates) {
			BigDecimal points20 = BigDecimal.ZERO;
			BigDecimal weights = BigDecimal.ZERO;
			for (WeightedModule module : modules) {
				List<CalcGrade> published = module.grades().stream()
						.filter(g -> g.counted() && g.publishedOn() != null && !g.publishedOn().isAfter(date))
						.toList();
				BigDecimal average = rawAverage(published);
				if (average != null) {
					points20 = points20.add(average.multiply(module.weight(), MC));
					weights = weights.add(module.weight());
				}
			}
			if (weights.signum() > 0) {
				points.add(new EvolutionPoint(date, round(points20.divide(weights, MC))));
			}
		}
		return points;
	}

	/**
	 * Part d'une évaluation dans son module : coef / Σ coefs de toutes les évaluations du module (y compris celles
	 * en attente). Arrondi HALF_UP à 4 décimales pour rester exploitable par le simulateur du front. Null si
	 * Σ coefs est nul.
	 */
	public BigDecimal weightInModule(BigDecimal coef, BigDecimal sumOfModuleCoefs) {
		if (sumOfModuleCoefs == null || sumOfModuleCoefs.signum() == 0) {
			return null;
		}
		return coef.divide(sumOfModuleCoefs, MC).setScale(WEIGHT_SCALE, RoundingMode.HALF_UP);
	}

	/** Moyenne pondérée pleine précision des notes comptées, null si Σ coef = 0. */
	private static BigDecimal rawAverage(List<CalcGrade> counted) {
		BigDecimal points = BigDecimal.ZERO;
		BigDecimal coefs = BigDecimal.ZERO;
		for (CalcGrade grade : counted) {
			points = points.add(grade.scoreOutOf20().multiply(grade.coefficient(), MC));
			coefs = coefs.add(grade.coefficient());
		}
		return coefs.signum() == 0 ? null : points.divide(coefs, MC);
	}

	static BigDecimal round(BigDecimal value) {
		return value.setScale(SCALE, RoundingMode.HALF_UP);
	}
}
