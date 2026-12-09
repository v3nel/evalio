package fr.evalio.backend.features.scodoc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Programme d'un formsemestre ({@code GET /formsemestre/{id}/programme}) : ses UE, ressources
 * et SAÉ, avec les coefficients.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProgrammeDto(
		List<ProgrammeUeDto> ues,
		List<ProgrammeModuleImplDto> ressources,
		List<ProgrammeModuleImplDto> saes) {
}
