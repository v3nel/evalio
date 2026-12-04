package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Module mis en œuvre dans le formsemestre (moduleimpl). Les enseignants et le responsable ne sont
 * pas repris.
 *
 * @param id id du moduleimpl (celui des clés {@code id} du bulletin)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProgrammeModuleImplDto(
		long id,
		@JsonProperty("module_id") long moduleId,
		ProgrammeModuleDto module) {
}
