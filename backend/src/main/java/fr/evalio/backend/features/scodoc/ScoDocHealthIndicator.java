package fr.evalio.backend.features.scodoc;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Composant {@code scoDoc} de {@code /actuator/health}.
 * <p>
 * Il ne fait pas partie du groupe {@code readiness} : une panne de ScoDoc ne doit pas retirer
 * Evalio du trafic, les notes déjà synchronisées restant consultables.
 * <ul>
 * <li>{@code UNKNOWN} si le compte de service n'est pas configuré (dev, tests) : n'affecte pas le
 * statut global ;</li>
 * <li>{@code UP} si un jeton est disponible (en cache ou obtenu) ;</li>
 * <li>{@code DOWN} sinon, avec seulement le type d'erreur (jamais le jeton ni de réponse brute).</li>
 * </ul>
 */
@Component
public class ScoDocHealthIndicator implements HealthIndicator {

	private final ScoDocAuth auth;

	public ScoDocHealthIndicator(ScoDocAuth auth) {
		this.auth = auth;
	}

	@Override
	public Health health() {
		if (!auth.isConfigured()) {
			return Health.unknown().withDetail("reason", "compte de service ScoDoc non configuré").build();
		}
		try {
			auth.token();
			return Health.up().build();
		}
		catch (RuntimeException ex) {
			return Health.down().withDetail("error", ex.getClass().getSimpleName()).build();
		}
	}

}
