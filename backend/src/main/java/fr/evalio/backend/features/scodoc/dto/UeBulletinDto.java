package fr.evalio.backend.features.scodoc.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * UE (compétence) du bulletin BUT. L'acronyme (ex. {@code "RT1.1"}) est la clé de la map
 * {@link BulletinDto#ues()}.
 *
 * @param type       type d'UE ScoDoc (0 = normale)
 * @param moyenne    moyenne de l'étudiant dans l'UE et statistiques de la promotion
 * @param bonus      bonus appliqué à l'UE (chaîne, ex. {@code "00.00"})
 * @param malus      malus appliqué à l'UE (chaîne)
 * @param ressources contributions des ressources à l'UE, par code de module
 * @param saes       contributions des SAÉ à l'UE, par code de module
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UeBulletinDto(
		long id,
		String titre,
		Integer numero,
		Integer type,
		String color,
		NoteDto moyenne,
		String bonus,
		String malus,
		@JsonProperty("ECTS") EctsDto ects,
		Map<String, UeModuleCoefDto> ressources,
		Map<String, UeModuleCoefDto> saes) {
}
