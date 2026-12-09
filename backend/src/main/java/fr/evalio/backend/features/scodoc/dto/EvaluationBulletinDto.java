package fr.evalio.backend.features.scodoc.dto;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Évaluation d'un module dans le bulletin.
 *
 * @param coef           coefficient de l'évaluation dans son module (chaîne, ex. {@code "01.00"})
 * @param evaluationType type ScoDoc (0 normale, 1 rattrapage, 2 session 2, 3 bonus)
 * @param date           date de l'évaluation : {@code "2022-01-15"} (ScoDoc 9.4) ou date-heure ISO
 *                       (ScoDoc 9.6+), {@code null} si non planifiée
 * @param poids          poids de l'évaluation par UE (clé : acronyme de l'UE, ex. {@code "RT1.1"}), en
 *                       {@link BigDecimal} et jamais en {@code double}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EvaluationBulletinDto(
		long id,
		String description,
		String coef,
		@JsonProperty("evaluation_type") int evaluationType,
		String date,
		NoteDto note,
		Map<String, BigDecimal> poids) {
}
