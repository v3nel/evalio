package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Moyenne officielle ScoDoc d'un module <strong>dans une UE donnée</strong> ({@code scope = MODULE_IN_UE}) : celle
 * qui entre réellement dans la moyenne de l'UE (la moyenne du module toutes UE confondues, {@code scope = MODULE}, peut
 * en différer pour une ressource qui compte dans plusieurs UE).
 *
 * @param moduleId module concerné
 * @param value moyenne de l'étudiant dans ce module pour cette UE (sur 20)
 */
public record ModuleInUeAverage(UUID moduleId, BigDecimal value) {
}
