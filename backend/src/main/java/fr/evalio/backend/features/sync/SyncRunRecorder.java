package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Écrit le début et la fin des runs dans {@code sync_run}, chacun dans sa <b>propre</b> transaction
 * ({@code REQUIRES_NEW}) : la ligne est enregistrée (et visible des autres connexions, donc du verrou) même si une
 * écriture de la synchronisation échoue et que sa transaction est annulée.
 */
@Component
public class SyncRunRecorder {

	/** Taille maximale de {@code error_summary}. */
	static final int MAX_ERROR_SUMMARY_LENGTH = 2000;

	static final String INTERRUPTED_SUMMARY =
			"Run interrompu (arrêt ou plantage de l'application) : marqué FAILED par le run suivant";

	private static final Logger log = LoggerFactory.getLogger(SyncRunRecorder.class);

	private final SyncRunRepository runs;
	private final Clock clock;

	public SyncRunRecorder(SyncRunRepository runs, Clock clock) {
		this.runs = runs;
		this.clock = clock;
	}

	/**
	 * Crée le run {@code RUNNING} dans sa propre transaction (sauvé même si la suite plante).
	 *
	 * @throws org.springframework.dao.DataIntegrityViolationException si un autre run est déjà {@code RUNNING}
	 *                                                                  (index unique partiel)
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public UUID start(SyncTrigger trigger, @Nullable String triggeredBy) {
		return runs.saveAndFlush(SyncRun.start(trigger, triggeredBy, clock.instant())).getId();
	}

	/** Termine le run avec le résultat de la synchronisation (compteurs, ids techniques seulement). */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void finish(SyncReport report) {
		runs.findById(report.runId()).ifPresentOrElse(
				run -> run.finish(report.status(), clock.instant(), report.students(), report.gradesUpserted(),
						report.errors(), truncate(report.errorSummary())),
				() -> log.warn("Run de synchronisation {} introuvable : fin non enregistrée", report.runId()));
	}

	/** Marque {@code FAILED} un run resté {@code RUNNING} après un plantage. */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void markInterrupted(UUID runId) {
		runs.findById(runId)
			.filter(run -> run.getStatus() == SyncStatus.RUNNING)
			.ifPresent(run -> run.finish(SyncStatus.FAILED, clock.instant(), run.getStudents(),
					run.getGradesUpserted(), run.getErrors() + 1, INTERRUPTED_SUMMARY));
	}

	static @Nullable String truncate(@Nullable String summary) {
		if (summary == null || summary.length() <= MAX_ERROR_SUMMARY_LENGTH) {
			return summary;
		}
		return summary.substring(0, MAX_ERROR_SUMMARY_LENGTH - 1) + "…";
	}

}
