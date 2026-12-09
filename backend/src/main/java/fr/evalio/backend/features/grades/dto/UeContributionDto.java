package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Contribution d'un module à une UE. Miroir exact de {@code UeContribution} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code ModuleDtoTest}).
 *
 * @param ueId uuid Evalio de l'UE ({@code ue.id}), jamais l'id ScoDoc
 * @param code code de l'UE, ex. {@code UE1.3}
 * @param title intitulé de l'UE
 * @param coefficient coefficient du module dans cette UE ({@code module_ue_coefficient.coefficient})
 */
public record UeContributionDto(
		UUID ueId,
		String code,
		String title,
		BigDecimal coefficient) {
}
