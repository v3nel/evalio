package fr.evalio.backend.features.scodoc.dto;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Bloc {@code "semestre"} du bulletin : moyenne générale et crédits.
 * <p>
 * Le rang, les groupes et les absences ne sont volontairement pas repris (minimisation).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SemestreBulletinDto(
		Integer numero,
		@JsonProperty("annee_universitaire") String anneeUniversitaire,
		@JsonProperty("date_debut") LocalDate dateDebut,
		@JsonProperty("date_fin") LocalDate dateFin,
		NoteDto notes,
		@JsonProperty("ECTS") EctsDto ects) {
}
