package fr.evalio.backend.features.catalog.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Un semestre de l'étudiant connecté, renvoyé par {@code GET /api/me/semesters}. Miroir exact de l'interface
 * {@code Semester} de {@code packages/shared/src/types.ts} (mêmes noms, mêmes types ; vérifié par
 * {@code SemesterDtoTest}).
 *
 * <p>
 * {@code id} est l'uuid Evalio du semestre, jamais l'identifiant {@code formsemestre_id} de ScoDoc : exposer l'id
 * ScoDoc couplerait le front (et ses URL) à ScoDoc et révélerait des identifiants internes de l'établissement ; avec
 * un uuid Evalio, la source de notes peut changer sans toucher au front.
 *
 * <p>
 * Les dates sortent en ISO {@code yyyy-MM-dd} (JSON par défaut de Spring Boot, pas de timestamps).
 *
 * @param id uuid Evalio du semestre ({@code semester.id})
 * @param code code du semestre, ex. {@code S4}
 * @param label libellé du semestre
 * @param academicYear libellé de l'année universitaire, ex. {@code 2026-2027} ({@code academic_year.label})
 * @param startDate premier jour du semestre
 * @param endDate dernier jour du semestre (inclus)
 * @param isCurrent {@code true} si le semestre contient la date du jour ({@code startDate <= aujourd'hui <=
 * endDate}, bornes incluses, horloge {@code Europe/Paris}) ; vrai pour <strong>un seul</strong> semestre au plus de
 * la liste (le plus récent si plusieurs se chevauchent), pour aucun entre deux semestres. Sérialisé en
 * {@code "isCurrent"} (et non {@code "current"}, nom que Jackson déduirait de l'accesseur {@code isCurrent()})
 */
@Schema(name = "Semester")
public record SemesterDto(
		UUID id,
		String code,
		String label,
		String academicYear,
		LocalDate startDate,
		LocalDate endDate,
		@JsonProperty("isCurrent") boolean isCurrent) {
}
