package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Une ressource ou une SAÉ dans la liste des notes. Miroir exact de {@code ModuleSummary} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code ModuleDtoTest}).
 *
 * @param id uuid Evalio du module ({@code module.id}), jamais l'id ScoDoc
 * @param code code du module, ex. {@code R1.03} ou {@code SAÉ1.01}
 * @param title intitulé
 * @param kind {@code RESSOURCE} ou {@code SAE}
 * @param coefficient coefficient du module : <strong>le plus grand</strong> de ses coefficients dans les UE (le
 * « coefficient principal », comme dans les maquettes du front : R1.01 pèse 6 dans l'UE1.1 et 2 dans l'UE1.2, son
 * coefficient affiché est 6, pas 8). 0 si le module ne compte dans aucune UE. Le coefficient dans une UE donnée est
 * dans {@code ueContributions}
 * @param average moyenne du module sur 20 : la moyenne officielle ScoDoc si elle existe, sinon le calcul local
 * ({@code GradeCalculator}), {@code null} si rien n'est compté
 * @param ueContributions UE auxquelles le module contribue, dans l'ordre des UE
 */
@Schema(name = "ModuleSummary")
public record ModuleSummaryDto(
		UUID id,
		String code,
		String title,
		@Schema(allowableValues = { "RESSOURCE", "SAE" }) String kind,
		BigDecimal coefficient,
		@Nullable BigDecimal average,
		List<UeContributionDto> ueContributions) {
}
