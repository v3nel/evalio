package fr.evalio.backend.features.scodoc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Ressource ou SAÉ du bulletin (le code, ex. {@code "R101"}, est la clé de la map
 * {@link BulletinDto#ressources()} / {@link BulletinDto#saes()}).
 *
 * @param id      id du moduleimpl dans ScoDoc
 * @param moyenne moyenne indicative du module (souvent vide : ScoDoc ne la publie pas toujours)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ModuleBulletinDto(
		long id,
		String titre,
		@JsonProperty("code_apogee") String codeApogee,
		NoteDto moyenne,
		List<EvaluationBulletinDto> evaluations) {
}
