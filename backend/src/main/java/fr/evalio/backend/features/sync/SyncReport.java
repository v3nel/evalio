package fr.evalio.backend.features.sync;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * Résultat d'un run de synchronisation. Ne contient que des compteurs et des identifiants techniques.
 *
 * @param semesters            semestres dont le référentiel a été écrit
 * @param skippedSemesters     semestres ignorés car leur année universitaire est purgée (RGPD, issue 27)
 * @param students             étudiants distincts dont au moins un bulletin a été écrit (colonne
 *                             {@code sync_run.students})
 * @param bulletins            bulletins (étudiant × semestre) écrits, publiés ou non
 * @param unpublishedBulletins parmi eux, bulletins non publiés : notes et moyennes existantes conservées
 * @param gradesUpserted       notes insérées ou modifiées (colonne {@code sync_run.grades_upserted}) ; 0 si rien n'a
 *                             changé
 * @param gradesDeleted        notes supprimées car absentes d'un bulletin publié
 * @param gradesSkipped        notes ignorées car leur évaluation est inconnue du référentiel (parcours)
 * @param errors               unités en échec (semestre, bulletin, arrêt) (colonne {@code sync_run.errors})
 * @param errorSummary         résumé des erreurs : ids techniques et types d'exception seulement
 */
public record SyncReport(
		UUID runId,
		SyncStatus status,
		Duration duration,
		int semesters,
		int skippedSemesters,
		int students,
		int bulletins,
		int unpublishedBulletins,
		int gradesUpserted,
		int gradesDeleted,
		int gradesSkipped,
		int errors,
		@Nullable String errorSummary) {

	public SyncReport {
		Objects.requireNonNull(runId, "runId");
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(duration, "duration");
	}

}
