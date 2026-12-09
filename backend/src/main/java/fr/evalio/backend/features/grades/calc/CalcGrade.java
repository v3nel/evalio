package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import fr.evalio.backend.features.grades.GradeStatus;

/**
 * Une note telle que le calcul la voit.
 *
 * @param status      statut ScoDoc (NOTE, ABS, ABJ, DISP, ATT)
 * @param score       note brute ; obligatoire pour NOTE, ignorée pour ABS (comptée 0), sans objet sinon
 * @param maxScore    barème (20, 10…) ; strictement positif pour une NOTE
 * @param coefficient coefficient de l'évaluation dans le module, positif ou nul
 * @param publishedOn date de publication (rejeu de l'évolution), peut être null
 */
public record CalcGrade(GradeStatus status, BigDecimal score, BigDecimal maxScore,
		BigDecimal coefficient, LocalDate publishedOn) {

	public CalcGrade {
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(coefficient, "coefficient");
		if (coefficient.signum() < 0) {
			throw new IllegalArgumentException("Coefficient négatif : " + coefficient);
		}
		if (status == GradeStatus.NOTE) {
			Objects.requireNonNull(score, "score d'une NOTE");
			if (maxScore == null || maxScore.signum() <= 0) {
				throw new IllegalArgumentException("Barème invalide pour une NOTE : " + maxScore);
			}
		}
	}

	/** NOTE et ABS entrent dans la moyenne ; ABJ, DISP et ATT en sont exclues. */
	public boolean counted() {
		return status == GradeStatus.NOTE || status == GradeStatus.ABS;
	}

	/** Note ramenée sur 20, en pleine précision (ABS → 0). Uniquement pour une note comptée. */
	BigDecimal scoreOutOf20() {
		if (status == GradeStatus.ABS) {
			return BigDecimal.ZERO;
		}
		return score.multiply(GradeCalculator.TWENTY).divide(maxScore, GradeCalculator.MC);
	}
}
