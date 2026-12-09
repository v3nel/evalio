package fr.evalio.backend.features.sync;

import java.util.UUID;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.web.RequestIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Synchronisation planifiée : appelle {@link SyncService#run} selon {@code evalio.sync.cron}, à l'heure de Paris.
 *
 * <p>Bean absent si {@code evalio.sync.enabled} n'est pas {@code true} (profil test, dev par défaut).
 *
 * <p>Pas de chevauchement : le planificateur ne programme l'échéance suivante qu'à la fin du run en cours, et
 * {@link SyncService#start} refuse un run si un autre (manuel) est déjà {@code RUNNING} ; ce refus est normal et
 * seulement tracé en {@code INFO}. Voir {@code SchedulingConfig}.
 */
@Component
@ConditionalOnProperty(name = "evalio.sync.enabled", havingValue = "true")
public class SyncJob {

	/** Initiateur des runs planifiés, enregistré dans {@code sync_run.triggered_by}. */
	static final String TRIGGERED_BY = "system";

	/** Préfixe du {@code requestId} des runs planifiés, pour les distinguer des requêtes HTTP dans les logs. */
	static final String REQUEST_ID_PREFIX = "job-";

	private static final Logger log = LoggerFactory.getLogger(SyncJob.class);

	private final SyncService syncService;

	public SyncJob(SyncService syncService) {
		this.syncService = syncService;
	}

	@Scheduled(cron = "${evalio.sync.cron}", zone = SyncSchedule.ZONE)
	public void runScheduledSync() {
		// Pas de requête HTTP ici, donc pas de RequestIdFilter : on pose nous-mêmes un requestId pour corréler les
		// logs du run (le syncRunId est ajouté ensuite par SyncService).
		MDC.put(RequestIdFilter.MDC_KEY, REQUEST_ID_PREFIX + UUID.randomUUID());
		try {
			SyncReport report = syncService.run(SyncTrigger.SCHEDULED, TRIGGERED_BY);
			if (report.status() == SyncStatus.FAILED) {
				log.warn("Synchronisation planifiée {} en échec ({} erreur(s)), nouvel essai à l'échéance suivante",
						report.runId(), report.errors());
			}
		}
		catch (ConflictException ex) {
			// un run (manuel) est déjà en cours : rien à faire, l'échéance suivante reprendra
			log.info("Synchronisation planifiée ignorée : une synchronisation est déjà en cours");
		}
		catch (RuntimeException ex) {
			// Ne remonte pas au planificateur (qui le loggerait avec la pile, message compris) : type seulement, sans
			// donnée personnelle. Le job reste planifié. Une erreur levée par execute() est déjà tracée dans sync_run ;
			// ici il s'agit surtout d'un échec de start() (base indisponible), donc sans ligne sync_run possible.
			log.error("Synchronisation planifiée non lancée : {}", SyncService.describe(ex));
		}
		finally {
			MDC.remove(RequestIdFilter.MDC_KEY);
		}
	}

}
