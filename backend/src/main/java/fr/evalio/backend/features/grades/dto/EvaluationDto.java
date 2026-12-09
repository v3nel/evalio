package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Une évaluation d'un module avec la note de l'étudiant connecté. Miroir exact de {@code Evaluation} de
 * {@code packages/shared/src/types.ts} (vérifié par {@code ModuleDtoTest}).
 *
 * @param id uuid Evalio de l'évaluation
 * @param title intitulé
 * @param type {@code TP}, {@code DS}, {@code Projet}, {@code Soutenance} ou {@code AUTRE} (ce dernier n'est pas dans
 * l'union TypeScript : voir la description de la PR)
 * @param date date de l'évaluation (ISO {@code yyyy-MM-dd}), {@code null} si ScoDoc ne la renseigne pas
 * @param coefficient coefficient de l'évaluation dans son module
 * @param grade note de l'étudiant
 * @param isNew {@code true} si la note a été vue pour la première fois après la connexion précédente de l'étudiant
 * (7 derniers jours à la première connexion) ; toujours {@code false} pour {@code ABJ}, {@code DISP} et {@code ATT}.
 * Sérialisé en {@code "isNew"} (et non {@code "new"}, nom que Jackson déduirait de l'accesseur {@code isNew()})
 * @param publishedAt instant où Evalio a vu la note pour la première fois ({@code grade.first_seen_at}), seulement
 * pour {@code NOTE} et {@code ABS}, {@code null} sinon
 * @param weightInModule part de l'évaluation dans son module (0 à 1, 4 décimales) : coefficient divisé par la somme
 * des coefficients de toutes les évaluations du module, y compris celles en attente ; {@code null} si cette somme
 * est nulle
 */
@Schema(name = "Evaluation")
public record EvaluationDto(
		UUID id,
		String title,
		@Schema(allowableValues = { "TP", "DS", "Projet", "Soutenance", "AUTRE" }) String type,
		@Nullable LocalDate date,
		BigDecimal coefficient,
		GradeDto grade,
		@JsonProperty("isNew") boolean isNew,
		@Nullable Instant publishedAt,
		@Nullable BigDecimal weightInModule) {
}
