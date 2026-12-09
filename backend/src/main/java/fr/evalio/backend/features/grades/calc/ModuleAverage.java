package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;

/**
 * Moyenne de module calculée localement (repli quand ScoDoc ne fournit pas de moyenne officielle).
 *
 * @param average             moyenne sur 20 arrondie HALF_UP à 2 décimales, null si rien n'est compté
 * @param countedEvaluations  évaluations NOTE + ABS
 * @param totalEvaluations    toutes les évaluations du module
 * @param absencesAsZero      évaluations ABS (comptées 0)
 * @param weightedFormula     formule affichée, ex. {@code (18 × 1 + 0 × 1) ÷ 2 = 9,00/20}
 */
public record ModuleAverage(BigDecimal average, int countedEvaluations, int totalEvaluations,
		int absencesAsZero, String weightedFormula) {
}
