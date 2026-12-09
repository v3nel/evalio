package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Moyenne officielle ScoDoc d'un module pour l'étudiant, avec les statistiques de promo publiées avec elle.
 *
 * @param moduleId module concerné
 * @param value moyenne de l'étudiant (sur 20)
 * @param promoAvg moyenne de la promo, {@code null} si ScoDoc ne la publie pas (option {@code show_moypromo})
 * @param promoCount effectif de la promo, {@code null} si ScoDoc ne le publie pas
 */
public record ModuleOfficialAverage(UUID moduleId, BigDecimal value, BigDecimal promoAvg, Integer promoCount) {
}
