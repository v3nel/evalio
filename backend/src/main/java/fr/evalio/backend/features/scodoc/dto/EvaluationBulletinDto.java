package fr.evalio.backend.features.scodoc.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Évaluation d'un module dans le bulletin.
 *
 * @param poids poids de l'évaluation par UE (clé : acronyme de l'UE, ex. {@code "RT1.1"})
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EvaluationBulletinDto(
		long id,
		String description,
		String coef,
		@JsonProperty("evaluation_type") int evaluationType,
		String date,
		NoteDto note,
		Map<String, Double> poids) {
}
