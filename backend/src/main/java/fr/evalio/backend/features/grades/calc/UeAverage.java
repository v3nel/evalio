package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;

/**
 * Moyenne d'UE (officielle ScoDoc) en entrée du calcul de l'alerte {@link Attention}.
 *
 * @param average null si ScoDoc n'a encore rien publié pour l'UE
 */
public record UeAverage(String ueId, String ueCode, BigDecimal average) {
}
