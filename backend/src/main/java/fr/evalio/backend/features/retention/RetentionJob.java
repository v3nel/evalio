package fr.evalio.backend.features.retention;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.web.RequestIdFilter;
import fr.evalio.backend.config.TimeConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Purge RGPD planifiée : appelle {@link RetentionService#purgeAllDue()} tous les jours à 3 h (heure de Paris).
 *
 * <p>
 * <b>Pourquoi tous les jours et pas seulement le 20 août ?</b> {@code purgeAllDue} purge toute année dont la date de
 * purge est atteinte et ne fait rien les 364 autres jours (une requête). Un cron limité au 20 août à 3 h ferait
 * dépendre une obligation légale d'une seule minute de l'année : application arrêtée ou synchronisation manuelle en
 * cours à ce moment-là, et les données resteraient un an de plus. Le passage quotidien rattrape le lendemain. Le
 * cron lu champ par champ, pour mémoire : {@code 0 0 3 20 8 *} = seconde 0, minute 0, 3 h, le 20, en août, tous les
 * jours de la semaine ; le nôtre ({@code 0 0 3 * * *}) laisse jour et mois libres.
 *
 * <p>
 * <b>Cohabitation avec la synchronisation.</b> Le planificateur de Spring Boot n'a qu'un thread : le job de synchro
 * (7 h - 21 h 30) et celui-ci ne s'exécutent jamais en même temps. Reste une synchro manuelle (admin, thread
 * d'arrière-plan) : la purge réelle refuse de démarrer tant qu'un run est {@code RUNNING} (409 {@code SYNC_RUNNING}),
 * et le job reprend le lendemain. Dans l'autre sens, une synchro qui démarre pendant la purge ignore déjà les années
 * dont la date de purge est atteinte ({@code SyncService}) : elle ne réécrit rien dans l'année en cours de suppression.
 *
 * <p>
 * Bean absent si {@code evalio.retention.enabled=false} (profil test) ; <b>actif si la propriété manque</b> : oublier
 * de la configurer en prod ne doit pas désactiver une obligation RGPD. Cron surchargeable par
 * {@code evalio.retention.cron}.
 *
 * <p>
 * RGPD : logs avec des compteurs et le libellé de l'année seulement, ni message d'exception ni donnée personnelle.
 */
@Component
@ConditionalOnProperty(name = "evalio.retention.enabled", havingValue = "true", matchIfMissing = true)
public class RetentionJob {

	/** Cron par défaut : tous les jours à 3 h. */
	static final String DEFAULT_CRON = "0 0 3 * * *";

	/** Préfixe du {@code requestId} des runs planifiés, comme {@code SyncJob}. */
	static final String REQUEST_ID_PREFIX = "job-";

	private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

	private final RetentionService retentionService;

	public RetentionJob(RetentionService retentionService) {
		this.retentionService = retentionService;
	}

	@Scheduled(cron = "${evalio.retention.cron:" + DEFAULT_CRON + "}", zone = TimeConfig.PARIS_ZONE_ID)
	public void purgeClosedYears() {
		MDC.put(RequestIdFilter.MDC_KEY, REQUEST_ID_PREFIX + UUID.randomUUID());
		try {
			List<PurgeReport> reports = retentionService.purgeAllDue();
			if (reports.isEmpty()) {
				log.debug("Purge RGPD : aucune année à purger");
			}
			else {
				log.info("Purge RGPD terminée : {} année(s) purgée(s), {} ligne(s) supprimée(s)", reports.size(),
						reports.stream().mapToLong(PurgeReport::total).sum());
			}
		}
		catch (ConflictException ex) {
			// Synchronisation en cours : rien n'a été supprimé, le passage de demain 3 h reprendra.
			log.warn("Purge RGPD reportée : une synchronisation est en cours, nouvel essai demain à 3 h");
		}
		catch (RuntimeException ex) {
			// Ne remonte pas au planificateur (qui loggerait la pile, message compris). Le détail par année est déjà
			// dans le log du service. À surveiller : une purge en échec est un retard RGPD.
			log.error("Purge RGPD en échec : {} ; nouvel essai demain à 3 h", ex.getClass().getSimpleName());
		}
		finally {
			MDC.remove(RequestIdFilter.MDC_KEY);
		}
	}

}
