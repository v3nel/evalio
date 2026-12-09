package fr.evalio.backend.features.sync;

import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.health.actuate.endpoint.AdditionalHealthEndpointPath;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroup;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroupsPostProcessor;
import org.springframework.boot.health.actuate.endpoint.HttpCodeStatusMapper;
import org.springframework.boot.health.actuate.endpoint.StatusAggregator;
import org.springframework.boot.actuate.endpoint.SecurityContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Sort {@code syncFreshness} de la santé principale ({@code /actuator/health}). Spring Boot y met d'office tous les
 * composants ; seuls les groupes nommés ({@code sync}, {@code readiness}) se restreignent par configuration. Sans
 * cela, une synchro en retard ferait passer {@code /actuator/health} en 503, donc alerterait comme une panne de
 * l'API. {@code syncFreshness} n'est joignable que par le groupe {@code sync} ({@code /actuator/health/sync}).
 *
 * <p>
 * Exécuté en premier : le décorateur des sondes liveness/readiness de Spring Boot enveloppe ensuite le résultat.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class SyncHealthGroupsPostProcessor implements HealthEndpointGroupsPostProcessor {

	@Override
	public HealthEndpointGroups postProcessHealthEndpointGroups(HealthEndpointGroups groups) {
		HealthEndpointGroup primary = new WithoutSyncFreshness(groups.getPrimary());
		return new HealthEndpointGroups() {

			@Override
			public HealthEndpointGroup getPrimary() {
				return primary;
			}

			@Override
			public Set<String> getNames() {
				return groups.getNames();
			}

			@Override
			public @Nullable HealthEndpointGroup get(String name) {
				return groups.get(name);
			}

		};
	}

	private record WithoutSyncFreshness(HealthEndpointGroup delegate) implements HealthEndpointGroup {

		@Override
		public boolean isMember(String name) {
			return !SyncFreshnessHealthIndicator.NAME.equals(name) && delegate.isMember(name);
		}

		@Override
		public boolean showComponents(SecurityContext securityContext) {
			return delegate.showComponents(securityContext);
		}

		@Override
		public boolean showDetails(SecurityContext securityContext) {
			return delegate.showDetails(securityContext);
		}

		@Override
		public StatusAggregator getStatusAggregator() {
			return delegate.getStatusAggregator();
		}

		@Override
		public HttpCodeStatusMapper getHttpCodeStatusMapper() {
			return delegate.getHttpCodeStatusMapper();
		}

		@Override
		public @Nullable AdditionalHealthEndpointPath getAdditionalPath() {
			return delegate.getAdditionalPath();
		}

	}

}
