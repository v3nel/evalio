package fr.evalio.backend.features.admin.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * État général d'Evalio pour l'admin ({@code GET /api/admin/status}). Uniquement des compteurs, des dates et des ids
 * techniques.
 *
 * @param lastSuccessAt       fin de la dernière synchronisation {@code SUCCESS}, {@code null} s'il n'y en a jamais eu
 * @param lastRun             run le plus récent quel que soit son état ({@code RUNNING} compris), {@code null} si
 *                            aucun
 * @param scodocReachable     {@code true} si l'indicateur de santé ScoDoc est {@code UP} (jeton obtenu) ;
 *                            {@code false} s'il est {@code DOWN} ou {@code UNKNOWN} (compte de service non configuré)
 * @param counts              volumes en base
 * @param academicYears       années universitaires présentes, de la plus ancienne à la plus récente
 * @param nextPurgeOn         prochaine date de purge RGPD (aujourd'hui ou plus tard) parmi les années présentes,
 *                            {@code null} si aucune
 * @param nextScheduledSyncAt prochain déclenchement de la synchronisation planifiée (heure de Paris, avec décalage),
 *                            {@code null} si la planification est désactivée
 */
@Schema(name = "AdminStatus")
public record AdminStatusDto(
		@Nullable Instant lastSuccessAt,
		@Nullable SyncRunDto lastRun,
		boolean scodocReachable,
		Counts counts,
		List<AcademicYearStatus> academicYears,
		@Nullable LocalDate nextPurgeOn,
		@Nullable OffsetDateTime nextScheduledSyncAt) {

	/**
	 * @param students       fiches étudiantes synchronisées
	 * @param linkedAccounts comptes Evalio liés à un étudiant
	 * @param grades         notes
	 */
	@Schema(name = "AdminStatusCounts")
	public record Counts(long students, long linkedAccounts, long grades) {
	}

	/** @param purgeDue {@code true} si la date de purge est atteinte : l'année n'est plus synchronisée */
	public record AcademicYearStatus(String label, LocalDate startDate, LocalDate endDate, LocalDate purgeOn,
			boolean purgeDue) {
	}

}
