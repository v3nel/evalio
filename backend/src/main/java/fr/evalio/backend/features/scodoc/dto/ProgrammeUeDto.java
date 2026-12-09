package fr.evalio.backend.features.scodoc.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** UE d'un programme. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProgrammeUeDto(
		long id,
		String acronyme,
		String titre,
		Integer numero,
		Integer type,
		BigDecimal ects,
		String color) {
}
