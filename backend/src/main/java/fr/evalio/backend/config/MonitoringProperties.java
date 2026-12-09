package fr.evalio.backend.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Supervision ({@code evalio.monitoring.*}, issue 34).
 *
 * @param syncFreshness seuil de l'indicateur de fraîcheur de la synchronisation
 * ({@code SyncFreshnessHealthIndicator}, groupe de santé {@code sync})
 */
@ConfigurationProperties(prefix = "evalio.monitoring")
@Validated
public record MonitoringProperties(@NotNull @Valid @DefaultValue SyncFreshness syncFreshness) {

	/**
	 * @param maxAge âge maximal de la dernière synchronisation réussie en période ouvrée (variable
	 * {@code EVALIO_MONITORING_SYNC_MAX_AGE}, 3 h par défaut). À garder supérieur à la période du cron de synchro.
	 */
	public record SyncFreshness(@NotNull @DefaultValue("3h") Duration maxAge) {

		public SyncFreshness {
			if (maxAge != null && (maxAge.isZero() || maxAge.isNegative())) {
				throw new IllegalArgumentException("evalio.monitoring.sync-freshness.max-age doit être positif");
			}
		}

	}

}
