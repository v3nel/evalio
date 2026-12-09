package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Optional;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.config.MonitoringProperties;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Composant {@code syncFreshness}, exposé par le seul groupe de santé {@code sync}
 * ({@code /actuator/health/sync}) : {@code DOWN} si aucune synchronisation réussie depuis {@code max-age} (3 h par
 * défaut) alors qu'elle était attendue. Il sert à être prévenu que les notes ne se mettent plus à jour.
 *
 * <p>
 * Il est volontairement absent de {@code /actuator/health}, de {@code liveness} et de {@code readiness}
 * ({@link SyncHealthGroupsPostProcessor}) : une panne de ScoDoc ne doit ni faire sortir l'API du trafic ni redémarrer
 * son conteneur, les notes déjà synchronisées restant consultables.
 *
 * <p>
 * <b>Quand est-elle « attendue » ?</b> Le calendrier vient du cron de {@link SyncSchedule}
 * ({@code evalio.sync.cron}), pas d'une plage d'heures codée ici. Le résultat est {@code UP} sauf si toutes ces
 * conditions sont réunies :
 * <ol>
 * <li>la synchronisation planifiée est active ({@code evalio.sync.enabled}, cron autre que {@code "-"}) ;</li>
 * <li>on est dans l'année universitaire en cours, avant sa date de purge RGPD ({@code evalio.retention}, 20 août
 * par défaut ; après la purge, {@code SyncService} refuse d'importer) ;</li>
 * <li>le cron ne laisse aucun trou plus long que {@code max-age} ni maintenant ni il y a {@code max-age} (voir
 * {@link #scheduledAround}) : de nuit, le dimanche, ou moins de {@code max-age} après le premier déclenchement de la
 * journée, une synchro de la veille est normale. Avec le cron de prod, la première alerte possible du matin tombe donc
 * à 10 h (7 h + 3 h) ;</li>
 * <li>aucun run {@code SUCCESS} ou {@code PARTIAL} ne s'est terminé depuis {@code max-age}. Un run {@code PARTIAL}
 * (erreurs, mais des bulletins écrits) compte : les notes se mettent à jour. Un run {@code FAILED} ne compte pas, et
 * un run {@code RUNNING} non plus : une synchro bloquée finit par alerter.</li>
 * </ol>
 * Sans aucun run réussi (base neuve), c'est {@code DOWN} dès que les conditions 1 à 3 sont réunies.
 *
 * <p>
 * Aucun détail (ni date, ni compteur) : {@code show-details: never} et l'indicateur n'en produit pas. L'horloge est
 * celle de l'application ({@link Clock} injectée, heure de Paris pour le cron).
 */
@Component
public class SyncFreshnessHealthIndicator implements HealthIndicator {

	/** Nom du composant dans les groupes de santé (nom du bean sans le suffixe {@code HealthIndicator}). */
	static final String NAME = "syncFreshness";

	/** Statuts d'un run qui prouve que les notes se mettent à jour. */
	private static final List<SyncStatus> FRESH_STATUSES = List.of(SyncStatus.SUCCESS, SyncStatus.PARTIAL);

	private static final Logger log = LoggerFactory.getLogger(SyncFreshnessHealthIndicator.class);

	private final SyncRunRepository runs;

	private final AcademicYearRepository academicYears;

	private final SyncSchedule schedule;

	private final MonthDay purgeDate;

	private final Duration maxAge;

	private final Clock clock;

	public SyncFreshnessHealthIndicator(SyncRunRepository runs, AcademicYearRepository academicYears,
			SyncSchedule schedule, EvalioProperties properties, MonitoringProperties monitoring, Clock clock) {
		this.runs = runs;
		this.academicYears = academicYears;
		this.schedule = schedule;
		this.purgeDate = properties.retention().purgeDate();
		this.maxAge = monitoring.syncFreshness().maxAge();
		this.clock = clock;
	}

	@Override
	public Health health() {
		try {
			return isOverdue() ? Health.down().build() : Health.up().build();
		}
		catch (RuntimeException ex) {
			// Base injoignable : la fraîcheur est invérifiable, donc DOWN. Type d'erreur seulement dans le log.
			log.warn("Fraîcheur de la synchronisation invérifiable : {}", ex.getClass().getSimpleName());
			return Health.down().build();
		}
	}

	private boolean isOverdue() {
		Instant now = clock.instant();
		Instant windowStart = now.minus(maxAge);
		if (!schedule.enabled() || !inAcademicYear(now) || !scheduledAround(now) || !scheduledAround(windowStart)) {
			return false;
		}
		return runs.findFirstByStatusInOrderByFinishedAtDesc(FRESH_STATUSES)
			.map(SyncRun::getFinishedAt)
			.filter(finishedAt -> !finishedAt.isBefore(windowStart))
			.isEmpty();
	}

	/**
	 * Vrai si {@code instant} tombe dans une plage où le cron déclenche sans trou de plus de {@code max-age} : le
	 * déclenchement qui précède {@code instant} et celui qui le suit sont distants d'au plus {@code max-age}. Calculé
	 * sans parcourir le cron : si le premier déclenchement {@code >= suivant - max-age} est antérieur au suivant, il
	 * existe un déclenchement précédent assez proche.
	 */
	private boolean scheduledAround(Instant instant) {
		Optional<Instant> next = schedule.nextTriggerAfter(instant).map(t -> t.toInstant());
		if (next.isEmpty()) {
			return false;
		}
		// Le cron a une résolution d'une seconde : « strictement après (suivant - max-age - 1 s) » = « >= suivant - max-age ».
		return schedule.nextTriggerAfter(next.get().minus(maxAge).minusSeconds(1))
			.map(t -> t.toInstant().isBefore(next.get()))
			.orElse(false);
	}

	/** Même découpage que {@code SyncWriter} : année « AAAA-AAAA » du 1er septembre à la date de purge. */
	private boolean inAcademicYear(Instant instant) {
		LocalDate today = instant.atZone(TimeConfig.PARIS_ZONE).toLocalDate();
		int startYear = today.getMonthValue() >= 9 ? today.getYear() : today.getYear() - 1;
		AcademicYearDates year = AcademicYearDates.of(startYear + "-" + (startYear + 1), purgeDate);
		return !year.isPurged(today) && !academicYears.existsByLabelAndPurgeOnLessThanEqual(year.label(), today);
	}

}
