package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Détail d'une UE. Miroir exact de {@code UeDetail} de {@code packages/shared/src/types.ts} (vérifié par
 * {@code UeDtoTest}) : {@code UeDetail extends UeSummary}, donc les six premiers champs sont ceux de
 * {@link UeSummaryDto} (un {@code record} ne pouvant pas en hériter, ils sont répétés ; {@link #summary()} les
 * reconstitue).
 *
 * @param semesterId uuid du semestre de l'UE
 * @param modules ressources et SAÉ de l'UE (celles qui ont une ligne de coefficient pour cette UE, même 0), dans l'ordre
 * du programme, avec leur coefficient dans cette UE et {@code averageInUe}
 * @param totalCoefficient Σ des coefficients de {@code modules}, dans cette UE
 * @param weightedFormula formule de la moyenne d'UE, ex. {@code 188,40 points ÷ 20 coefficients = 9,42/20}, ou
 * {@code Moyenne officielle ScoDoc} / {@code Aucune moyenne d'UE publiée} (voir {@code FormulaFormatter#ueFormula})
 * @param upcomingEvaluations évaluations des modules de l'UE sans note (ou en attente), datées d'aujourd'hui ou
 * plus tard, de la plus proche à la plus lointaine
 */
@Schema(name = "UeDetail")
public record UeDetailDto(
		UUID id,
		String code,
		String title,
		@Nullable BigDecimal average,
		@Schema(allowableValues = { "validee", "en_cours", "non_validee" }) String status,
		BigDecimal ects,
		UUID semesterId,
		List<UeModuleDto> modules,
		BigDecimal totalCoefficient,
		String weightedFormula,
		List<UpcomingEvaluationDto> upcomingEvaluations) {

	/** La partie {@code UeSummary} de ce détail. */
	public UeSummaryDto summary() {
		return new UeSummaryDto(id, code, title, average, status, ects);
	}

}
