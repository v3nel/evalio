package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Optional;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.config.TimeConfig;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * Planification de la synchronisation ({@code evalio.sync.enabled} et {@code evalio.sync.cron}) : sert au job
 * ({@link SyncJob}) et à l'état exposé aux admins ({@code /api/admin/status}, issue 26) pour afficher le prochain
 * déclenchement.
 *
 * <p>Le cron est analysé au démarrage, même quand la sync est désactivée : un cron invalide fait échouer le démarrage
 * au lieu d'être découvert le jour où on active la sync. La valeur {@code "-"} ({@link Scheduled#CRON_DISABLED})
 * désactive la planification, comme pour {@code @Scheduled}.
 */
@Component
public class SyncSchedule {

	/** Fuseau du cron : celui de l'université, pas celui de la JVM (souvent UTC dans un conteneur). */
	public static final String ZONE = TimeConfig.PARIS_ZONE_ID;

	private static final Logger log = LoggerFactory.getLogger(SyncSchedule.class);

	private final boolean enabled;
	private final String cron;
	private final @Nullable CronExpression expression;
	private final Clock clock;

	public SyncSchedule(EvalioProperties properties, Clock clock) {
		this.enabled = properties.sync().enabled();
		this.cron = properties.sync().cron();
		this.expression = parse(cron);
		this.clock = clock;
	}

	/** Vrai si le job planifié tourne : {@code evalio.sync.enabled=true} et un cron autre que {@code "-"}. */
	public boolean enabled() {
		return enabled && expression != null;
	}

	/** Le cron Spring configuré (6 champs, secondes d'abord). */
	public String cron() {
		return cron;
	}

	/** Prochain déclenchement prévu (heure de Paris) ; vide si la planification est désactivée. */
	public Optional<ZonedDateTime> nextTrigger() {
		return nextTriggerAfter(clock.instant());
	}

	/** Premier déclenchement strictement après {@code instant} (heure de Paris) ; vide si désactivée. */
	public Optional<ZonedDateTime> nextTriggerAfter(Instant instant) {
		if (!enabled()) {
			return Optional.empty();
		}
		return Optional.ofNullable(expression.next(instant.atZone(TimeConfig.PARIS_ZONE)));
	}

	@EventListener(ApplicationReadyEvent.class)
	void logSchedule() {
		if (enabled()) {
			log.info("Synchronisation planifiée active : cron « {} » ({}), prochain déclenchement {}", cron, ZONE,
					nextTrigger().map(Object::toString).orElse("aucun"));
		}
		else {
			log.info("Synchronisation planifiée désactivée (evalio.sync.enabled={}, cron « {} »)", enabled, cron);
		}
	}

	private static @Nullable CronExpression parse(String cron) {
		if (Scheduled.CRON_DISABLED.equals(cron)) {
			return null;
		}
		try {
			return CronExpression.parse(cron);
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("evalio.sync.cron invalide (cron Spring à 6 champs attendu, ex. "
					+ "« 0 */30 7-21 * * MON-SAT ») : " + ex.getMessage(), ex);
		}
	}

}
