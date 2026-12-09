package fr.evalio.backend.features.grades.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import fr.evalio.backend.features.catalog.dto.SemesterDto;
import fr.evalio.backend.features.grades.calc.Attention;
import fr.evalio.backend.features.grades.calc.EvolutionPoint;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Tout ce qu'affiche la page d'accueil, en un seul appel ({@code GET /api/me/dashboard?semesterId=}). Miroir exact de
 * {@code Dashboard} de {@code packages/shared/src/types.ts} (vérifié par {@code DashboardDtoTest}) ; les types
 * {@link EvolutionPoint} et {@link Attention} du calcul ont déjà les champs de {@code EvolutionPoint} et
 * {@code Attention} de {@code types.ts}.
 *
 * @param semester le semestre demandé (comme dans {@code GET /api/me/semesters}, {@code isCurrent} compris)
 * @param overallAverage moyenne générale <strong>officielle</strong> ScoDoc du semestre ({@code scope = SEMESTER}),
 * {@code null} tant que ScoDoc n'en a pas publié : elle n'est jamais recalculée
 * @param ueAverages les UE du semestre avec moyenne officielle et statut (même contenu que {@code GET /api/me/ues})
 * @param recentGrades au plus 10 notes, de la plus récemment vue à la plus ancienne
 * @param lastSyncAt fin de la dernière synchronisation ScoDoc réussie ({@code SUCCESS} ou {@code PARTIAL}), commune à
 * tous les étudiants ; <strong>{@code null} tant qu'aucune n'a réussi</strong> : {@code types.ts} doit la typer
 * {@code string | null} (écart n°8 de {@code etude.md}) et le front n'afficher « Mis à jour le … » que si elle existe
 * @param source toujours {@code "SCODOC"}
 * @param evolution moyenne générale à chaque date où une note a été publiée (rejeu, voir
 * {@code GradeCalculator#evolution}), vide s'il n'y a rien à rejouer
 * @param attention l'UE non validée la plus proche de 10 ({@code pointsMissing = 10 - moyenne}), {@code null} si
 * toutes les UE sont à 10 ou plus (ou sans moyenne)
 */
@Schema(name = "Dashboard")
public record DashboardDto(
		SemesterDto semester,
		@Nullable BigDecimal overallAverage,
		List<UeSummaryDto> ueAverages,
		List<RecentGradeDto> recentGrades,
		@Nullable Instant lastSyncAt,
		@Schema(allowableValues = { "SCODOC" }) String source,
		List<EvolutionPoint> evolution,
		@Nullable Attention attention) {
}
