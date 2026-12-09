package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Une ressource ou une SAÉ dans le détail d'une UE : un {@code ModuleSummary} de {@code types.ts} (mêmes sept
 * premiers champs, dans le même ordre, vérifié par {@code UeDtoTest}) dont le {@code coefficient} est celui du module
 * <strong>dans cette UE</strong>, plus {@code averageInUe}.
 *
 * <p>
 * {@code averageInUe} n'existe pas dans {@code types.ts} : champ ajouté en fin d'objet (issue 22, « Tu es en avance »),
 * donc sans effet sur un client qui l'ignore. Le front doit déclarer {@code UeDetail.modules} en
 * {@code UeModuleSummary[]} ({@code ModuleSummary} + {@code averageInUe: number | null}).
 *
 * @param id uuid Evalio du module
 * @param code code du module, ex. {@code R1.03}
 * @param title intitulé
 * @param kind {@code RESSOURCE} ou {@code SAE}
 * @param coefficient coefficient du module <strong>dans cette UE</strong> ({@code module_ue_coefficient}), et non le
 * coefficient principal de {@code GET /api/me/ressources}
 * @param average moyenne du module toutes UE confondues (officielle {@code MODULE}, sinon calcul local), comme
 * {@code ModuleSummary.average}
 * @param ueContributions toutes les UE auxquelles le module contribue, comme {@code ModuleSummary}
 * @param averageInUe moyenne officielle ScoDoc du module <strong>dans cette UE</strong> ({@code MODULE_IN_UE}), celle
 * qui entre dans la moyenne de l'UE ; {@code null} si ScoDoc ne la publie pas (jamais déduite par calcul local)
 */
@Schema(name = "UeModuleSummary")
public record UeModuleDto(
		UUID id,
		String code,
		String title,
		@Schema(allowableValues = { "RESSOURCE", "SAE" }) String kind,
		BigDecimal coefficient,
		@Nullable BigDecimal average,
		List<UeContributionDto> ueContributions,
		@Nullable BigDecimal averageInUe) {
}
