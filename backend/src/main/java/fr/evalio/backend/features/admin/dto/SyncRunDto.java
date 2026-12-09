package fr.evalio.backend.features.admin.dto;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncStatus;
import fr.evalio.backend.features.sync.SyncTrigger;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Un run de synchronisation vu par l'admin. Aucune donnée personnelle : {@code errorSummary} ne contient que des ids
 * techniques (etudid, formsemestre) et des types d'exception ; {@code triggered_by} (id du compte admin) n'est pas
 * exposé, l'auteur d'un lancement manuel est dans le journal d'audit.
 *
 * @param finishedAt   {@code null} tant que le run est {@code RUNNING}
 * @param durationMs   {@code finishedAt - startedAt} en millisecondes, {@code null} tant que le run est en cours
 * @param students     étudiants dont au moins un bulletin a été écrit
 * @param gradesUpserted notes insérées ou modifiées
 * @param errors       unités en échec (semestre, bulletin, arrêt)
 */
@Schema(name = "SyncRun")
public record SyncRunDto(
		UUID id,
		SyncTrigger trigger,
		SyncStatus status,
		Instant startedAt,
		@Nullable Instant finishedAt,
		@Nullable Long durationMs,
		int students,
		int gradesUpserted,
		int errors,
		@Nullable String errorSummary) {

	public static SyncRunDto from(SyncRun run) {
		Instant finishedAt = run.getFinishedAt();
		Long durationMs = (finishedAt == null) ? null : Duration.between(run.getStartedAt(), finishedAt).toMillis();
		return new SyncRunDto(run.getId(), run.getTrigger(), run.getStatus(), run.getStartedAt(), finishedAt,
				durationMs, run.getStudents(), run.getGradesUpserted(), run.getErrors(), run.getErrorSummary());
	}

}
