package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Note d'un étudiant à une évaluation. Miroir exact de {@code GradeValue} de {@code packages/shared/src/types.ts}
 * (le type TypeScript s'appelle {@code GradeValue} ; l'issue 21 le nomme {@code GradeDto}).
 *
 * @param status {@code NOTE}, {@code ABS}, {@code ABJ}, {@code DISP} ou {@code ATT} ({@code GradeStatus}). Une
 * évaluation pour laquelle l'étudiant n'a encore aucune ligne {@code grade} sort en {@code ATT} (en attente)
 * @param score note brute (sur {@code maxScore}), {@code null} sauf pour {@code NOTE} et pour une {@code ABS}
 * qui porte une valeur (la moyenne la compte 0 dans tous les cas)
 * @param maxScore barème, en général 20 (20 pour une évaluation sans note)
 */
@Schema(name = "GradeValue")
public record GradeDto(
		@Schema(allowableValues = { "NOTE", "ABS", "ABJ", "DISP", "ATT" }) String status,
		@Nullable BigDecimal score,
		BigDecimal maxScore) {
}
