package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Parcours BUT ouvert dans un formsemestre (ex. {@code code = "A"}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FormSemestreParcoursDto(String code, String libelle) {
}
