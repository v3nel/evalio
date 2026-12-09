package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Une UE dans la liste des UE (et dans le tableau de bord). Miroir exact de {@code UeSummary} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code UeDtoTest}).
 *
 * @param id uuid Evalio de l'UE ({@code ue.id}), jamais l'id ScoDoc
 * @param code code de l'UE, ex. {@code UE1.3}
 * @param title intitulé
 * @param average moyenne <strong>officielle</strong> ScoDoc de l'UE sur 20 (une moyenne d'UE BUT dépend des poids par
 * UE : elle n'est jamais recalculée à la main), {@code null} tant que ScoDoc n'en a pas publié
 * @param status {@code validee}, {@code en_cours} ou {@code non_validee} (les valeurs de {@code UeValidationStatus}) :
 * moyenne &lt; 10 non validée ; ≥ 10 validée si plus aucune évaluation de l'UE n'est en attente, en cours sinon ;
 * pas de moyenne : en cours
 * @param ects crédits ECTS ; {@code 0} si ScoDoc ne les renseigne pas ({@code number} non nul dans {@code types.ts})
 */
public record UeSummaryDto(
		UUID id,
		String code,
		String title,
		BigDecimal average,
		String status,
		BigDecimal ects) {
}
