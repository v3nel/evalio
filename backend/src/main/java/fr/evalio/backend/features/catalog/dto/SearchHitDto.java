package fr.evalio.backend.features.catalog.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Un résultat de recherche. Miroir exact de {@code SearchHit} de {@code packages/shared/src/types.ts} (vérifié par
 * {@code SearchHitDtoTest}).
 *
 * @param id uuid Evalio de l'UE ({@code ue.id}) ou du module ({@code module.id}), jamais l'id ScoDoc : il s'utilise tel
 * quel dans {@code GET /api/me/ues/{ueId}} ({@code kind = ue}) ou {@code GET /api/me/ressources/{id}}
 * ({@code ressource} et {@code sae})
 * @param kind {@code ue}, {@code ressource} ou {@code sae} (en minuscules, contrairement au {@code kind} des modules)
 * @param code code de l'UE ou du module, ex. {@code UE1.1} ou {@code R1.01}
 * @param title intitulé
 */
@Schema(name = "SearchHit")
public record SearchHitDto(UUID id,
		@Schema(allowableValues = { "ue", "ressource", "sae" }) String kind, String code, String title) {
}
