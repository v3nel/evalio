package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.util.Objects;

import fr.evalio.backend.features.grades.AverageScope;
import org.jspecify.annotations.Nullable;

/**
 * Une moyenne officielle d'un étudiant, avec les statistiques de la promo.
 *
 * <p>Mêmes règles que la table {@code official_average} : {@code ueCode} est renseigné pour UE et MODULE_IN_UE,
 * {@code moduleCode} pour MODULE et MODULE_IN_UE, aucun des deux pour SEMESTER.
 *
 * @param promoAvg   moyenne de la promo, absente si la source ne la donne pas
 * @param promoCount effectif de la promo, absent si la source ne le donne pas
 * @param rank       rang de l'étudiant (1 = premier), absent si la source ne le publie pas
 */
public record SourceAverage(
		AverageScope scope,
		@Nullable String ueCode,
		@Nullable String moduleCode,
		BigDecimal value,
		@Nullable BigDecimal promoAvg,
		@Nullable Integer promoCount,
		@Nullable Integer rank) {

	public SourceAverage {
		Objects.requireNonNull(scope, "scope");
		Objects.requireNonNull(value, "value");
		if (promoCount != null && promoCount < 0) {
			throw new IllegalArgumentException("Effectif de promo négatif : " + promoCount);
		}
		if (rank != null && rank < 1) {
			throw new IllegalArgumentException("Rang invalide : " + rank);
		}
		boolean needsUe = scope == AverageScope.UE || scope == AverageScope.MODULE_IN_UE;
		boolean needsModule = scope == AverageScope.MODULE || scope == AverageScope.MODULE_IN_UE;
		if (needsUe != (ueCode != null) || needsModule != (moduleCode != null)) {
			throw new IllegalArgumentException(
					"Moyenne " + scope + " incohérente : ueCode=" + ueCode + ", moduleCode=" + moduleCode);
		}
	}

}
