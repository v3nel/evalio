package fr.evalio.backend.features.grades.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Une note récente du tableau de bord ({@code GET /api/me/dashboard}). Miroir exact de {@code RecentGrade} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code DashboardDtoTest}).
 *
 * @param evaluationId uuid Evalio de l'évaluation (clé de la liste côté front)
 * @param moduleId uuid Evalio du module (lien vers le détail de la ressource ou de la SAÉ)
 * @param moduleCode code du module, ex. {@code R1.03}
 * @param moduleTitle intitulé du module
 * @param evaluationTitle intitulé de l'évaluation
 * @param type {@code TP}, {@code DS}, {@code Projet}, {@code Soutenance} ou {@code AUTRE} (ce dernier n'est pas dans
 * l'union TypeScript, comme pour {@link EvaluationDto#type()})
 * @param date date de l'évaluation (ISO {@code yyyy-MM-dd}) ; à défaut (ScoDoc ne la renseigne pas), jour où Evalio a
 * vu la note pour la première fois (fuseau de Paris), car {@code date} n'est pas nullable dans {@code types.ts}
 * @param grade note de l'étudiant ({@code NOTE}, {@code ABS}, {@code ABJ} ou {@code DISP} : jamais {@code ATT})
 * @param isNew {@code true} si la note a été vue pour la première fois après la connexion précédente de l'étudiant
 * ({@code NewGradePolicy}) ; toujours {@code false} pour {@code ABJ} et {@code DISP}. Sérialisé en {@code "isNew"} (et
 * non {@code "new"}, nom que Jackson déduirait de l'accesseur {@code isNew()})
 */
@Schema(name = "RecentGrade")
public record RecentGradeDto(
		UUID evaluationId,
		UUID moduleId,
		String moduleCode,
		String moduleTitle,
		String evaluationTitle,
		@Schema(allowableValues = { "TP", "DS", "Projet", "Soutenance", "AUTRE" }) String type,
		LocalDate date,
		GradeDto grade,
		@JsonProperty("isNew") boolean isNew) {
}
