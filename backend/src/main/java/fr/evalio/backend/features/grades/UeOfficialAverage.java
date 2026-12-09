package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Moyenne officielle ScoDoc d'une UE pour l'étudiant ({@code scope = UE}).
 *
 * @param ueId UE concernée
 * @param value moyenne de l'étudiant (sur 20)
 */
public record UeOfficialAverage(UUID ueId, BigDecimal value) {
}
