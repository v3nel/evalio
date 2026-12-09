package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.util.Objects;

import fr.evalio.backend.features.grades.GradeStatus;
import org.jspecify.annotations.Nullable;

/**
 * La note d'un étudiant à une évaluation.
 *
 * <p>Mêmes règles que la table {@code grade} : {@code score} est obligatoire pour NOTE, permis pour ABS (compté 0)
 * et absent pour ABJ, DISP et ATT.
 *
 * @param evaluationExternalId id côté source de l'évaluation (voir {@link SourceEvaluation#externalId()})
 * @param maxScore             barème, en général 20
 */
public record SourceGrade(
		long evaluationExternalId,
		GradeStatus status,
		@Nullable BigDecimal score,
		BigDecimal maxScore) {

	public SourceGrade {
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(maxScore, "maxScore");
		if (status == GradeStatus.NOTE && score == null) {
			throw new IllegalArgumentException("Une note NOTE doit avoir une valeur (évaluation " + evaluationExternalId + ")");
		}
		if (score != null && status != GradeStatus.NOTE && status != GradeStatus.ABS) {
			throw new IllegalArgumentException(
					"Une note " + status + " ne peut pas avoir de valeur (évaluation " + evaluationExternalId + ")");
		}
	}

}
