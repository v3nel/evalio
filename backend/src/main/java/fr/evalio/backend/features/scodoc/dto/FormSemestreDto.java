package fr.evalio.backend.features.scodoc.dto;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Formsemestre (« semestre » de formation) ScoDoc.
 *
 * @param id            formsemestre_id
 * @param semestreId    indice du semestre dans la formation (1 pour S1, ...)
 * @param anneeScolaire année de début de l'année scolaire (2025 pour 2025-2026)
 * @param etat          vrai si le semestre n'est pas verrouillé
 * @param modalite      {@code "FI"}, {@code "FAP"}...
 * @param departement   département du formsemestre (absent selon les versions de ScoDoc)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FormSemestreDto(
		long id,
		String titre,
		@JsonProperty("titre_num") String titreNum,
		@JsonProperty("semestre_id") int semestreId,
		@JsonProperty("annee_scolaire") Integer anneeScolaire,
		@JsonProperty("date_debut_iso") LocalDate dateDebut,
		@JsonProperty("date_fin_iso") LocalDate dateFin,
		boolean etat,
		String modalite,
		@JsonProperty("dept_id") Long deptId,
		@JsonProperty("formation_id") Long formationId,
		List<FormSemestreParcoursDto> parcours,
		DepartementDto departement) {
}
