package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Groupe d'un étudiant dans une partition du formsemestre (TD, TP...).
 *
 * @param partitionName nom de la partition ; {@code null} pour la partition par défaut (« tous »)
 * @param groupName     nom du groupe, par exemple {@code "A"} ou {@code "S4"}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GroupeDto(
		@JsonProperty("partition_name") String partitionName,
		@JsonProperty("group_name") String groupName) {
}
