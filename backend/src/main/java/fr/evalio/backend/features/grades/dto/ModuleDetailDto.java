package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Détail d'une ressource ou d'une SAÉ. Miroir exact de {@code ModuleDetail} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code ModuleDtoTest}) : {@code ModuleDetail extends
 * ModuleSummary}, donc les sept premiers champs sont ceux de {@link ModuleSummaryDto} (un {@code record} ne pouvant
 * pas en hériter, ils sont répétés ; {@link #summary()} les reconstitue).
 *
 * @param semesterId uuid du semestre du module
 * @param evaluations évaluations du module, de la plus récente à la plus ancienne (sans date : en dernier)
 * @param countedEvaluations évaluations comptées dans la moyenne ({@code NOTE} et {@code ABS})
 * @param totalEvaluations toutes les évaluations du module
 * @param absencesAsZero évaluations {@code ABS}, comptées 0/20
 * @param promotionAverage moyenne de la promotion pour ce module, {@code null} si ScoDoc ne la publie pas ou si
 * l'effectif est inférieur à {@code evalio.privacy.min-group-size} (confidentialité)
 * @param promotionCount effectif de la promotion, 0 quand {@code promotionAverage} est {@code null}
 * @param weightedFormula formule de la moyenne, ex. {@code (18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20}, ou
 * {@code Moyenne officielle ScoDoc} / {@code Aucune note comptée} (voir {@code FormulaFormatter})
 */
@Schema(name = "ModuleDetail")
public record ModuleDetailDto(
		UUID id,
		String code,
		String title,
		@Schema(allowableValues = { "RESSOURCE", "SAE" }) String kind,
		BigDecimal coefficient,
		@Nullable BigDecimal average,
		List<UeContributionDto> ueContributions,
		UUID semesterId,
		List<EvaluationDto> evaluations,
		int countedEvaluations,
		int totalEvaluations,
		int absencesAsZero,
		@Nullable BigDecimal promotionAverage,
		int promotionCount,
		String weightedFormula) {

	/** La partie {@code ModuleSummary} de ce détail. */
	public ModuleSummaryDto summary() {
		return new ModuleSummaryDto(id, code, title, kind, coefficient, average, ueContributions);
	}

}
