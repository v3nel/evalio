package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Rang de l'étudiant dans le semestre (bloc {@code semestre.rang} du bulletin). Les rangs par groupe
 * ne sont pas repris.
 *
 * @param value rang, par exemple {@code "10"} ou {@code "3 ex"} en cas d'ex æquo
 * @param total effectif classé
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RangDto(String value, Integer total) {
}
