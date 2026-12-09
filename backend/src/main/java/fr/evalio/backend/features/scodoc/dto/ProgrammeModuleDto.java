package fr.evalio.backend.features.scodoc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Module du programme (ressource ou SAÉ).
 *
 * @param code       code du module (ex. {@code "R101"}, {@code "SAE11"})
 * @param moduleType type ScoDoc (2 = ressource, 3 = SAÉ)
 * @param ueCoefs    coefficients du module dans chaque UE
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProgrammeModuleDto(
		long id,
		String code,
		String titre,
		String abbrev,
		@JsonProperty("module_type") Integer moduleType,
		@JsonProperty("semestre_id") Integer semestreId,
		@JsonProperty("ue_coefs") List<ModuleUeCoefDto> ueCoefs) {
}
