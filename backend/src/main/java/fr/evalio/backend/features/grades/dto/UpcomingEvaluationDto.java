package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Une évaluation à venir d'une UE, pour le simulateur « Quelle note me faut-il ? ». Miroir exact de
 * {@code UpcomingEvaluation} de {@code packages/shared/src/types.ts} (vérifié par {@code UeDtoTest}).
 *
 * @param id uuid Evalio de l'évaluation
 * @param label {@code <code du module> · <intitulé>}, ex. {@code SAÉ1.03 · Soutenance finale}
 * @param date date de l'évaluation (ISO {@code yyyy-MM-dd}), aujourd'hui ou plus tard ; jamais {@code null} (une
 * évaluation sans date n'est pas « à venir »)
 * @param moduleId uuid du module évalué
 * @param moduleCode code du module
 * @param moduleTitle intitulé du module
 * @param moduleKind {@code RESSOURCE} ou {@code SAE}
 * @param weightInModule part de l'évaluation dans son module (0 à 1, 4 décimales) : coefficient divisé par la somme
 * des coefficients de toutes les évaluations du module (y compris en attente) ; {@code 0} si cette somme est nulle
 * @param ueCoefficient coefficient du module dans cette UE
 * @param currentModuleAverage moyenne actuelle du module (la même que {@code ModuleSummary.average} : officielle
 * sinon calcul local), {@code null} si rien n'est encore compté
 */
@Schema(name = "UpcomingEvaluation")
public record UpcomingEvaluationDto(
		UUID id,
		String label,
		LocalDate date,
		UUID moduleId,
		String moduleCode,
		String moduleTitle,
		@Schema(allowableValues = { "RESSOURCE", "SAE" }) String moduleKind,
		BigDecimal weightInModule,
		BigDecimal ueCoefficient,
		@Nullable BigDecimal currentModuleAverage) {
}
