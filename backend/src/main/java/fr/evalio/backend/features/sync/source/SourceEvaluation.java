package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

import fr.evalio.backend.features.catalog.EvaluationType;
import org.jspecify.annotations.Nullable;

/**
 * Une évaluation d'un module.
 *
 * @param externalId      id côté source (evaluation_id pour ScoDoc)
 * @param moduleCode      code du module évalué (voir {@link SourceModule#code()})
 * @param date            date de l'évaluation, absente si elle n'est pas encore planifiée
 * @param coefficient     coefficient de l'évaluation dans son module
 * @param weightByUeCode  poids de l'évaluation vers chaque UE (BUT), indexé par code d'UE
 */
public record SourceEvaluation(
		long externalId,
		String moduleCode,
		String title,
		EvaluationType type,
		@Nullable LocalDate date,
		BigDecimal coefficient,
		Map<String, BigDecimal> weightByUeCode) {

	public SourceEvaluation {
		Objects.requireNonNull(moduleCode, "moduleCode");
		Objects.requireNonNull(title, "title");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(coefficient, "coefficient");
		weightByUeCode = Map.copyOf(weightByUeCode);
	}

}
