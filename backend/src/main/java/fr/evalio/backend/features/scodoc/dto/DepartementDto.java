package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Département ScoDoc, réduit à son acronyme (ex. {@code "INFO"}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DepartementDto(long id, String acronym) {
}
