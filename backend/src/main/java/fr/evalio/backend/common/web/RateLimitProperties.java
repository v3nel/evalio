package fr.evalio.backend.common.web;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Réglages de la limitation de débit ({@code evalio.rate-limit.*}). Sans réglage, les valeurs de
 * {@link RateLimitRule} s'appliquent.
 *
 * <pre>{@code
 * evalio:
 *   rate-limit:
 *     enabled: true
 *     max-buckets: 100000
 *     limits:
 *       export: { capacity: 3, period: 1h }
 * }</pre>
 *
 * @param enabled {@code false} désactive le filtre (jamais en prod)
 * @param maxBuckets nombre maximal de seaux gardés en mémoire (au-delà, les plus anciennement utilisés sont retirés)
 * @param limits surcharges par règle ({@code cas-login}, {@code search}, {@code export}, {@code default})
 */
@ConfigurationProperties(prefix = "evalio.rate-limit")
@Validated
public record RateLimitProperties(
		@DefaultValue("true") boolean enabled,
		@DefaultValue("100000") @Positive long maxBuckets,
		@DefaultValue Map<RateLimitRule, @Valid Limit> limits) {

	public RateLimitProperties {
		limits = limits == null ? Map.of() : Map.copyOf(limits);
	}

	/** Valeurs par défaut des règles, filtre actif. */
	public static RateLimitProperties defaults() {
		return new RateLimitProperties(true, 100_000, Map.of());
	}

	public RateLimitProperties withLimit(RateLimitRule rule, long capacity, Duration period) {
		Map<RateLimitRule, Limit> copy = new EnumMap<>(RateLimitRule.class);
		copy.putAll(limits);
		copy.put(rule, new Limit(capacity, period));
		return new RateLimitProperties(enabled, maxBuckets, copy);
	}

	public long capacityOf(RateLimitRule rule) {
		Limit limit = limits.get(rule);
		return limit != null && limit.capacity() != null ? limit.capacity() : rule.capacity();
	}

	public Duration periodOf(RateLimitRule rule) {
		Limit limit = limits.get(rule);
		return limit != null && limit.period() != null ? limit.period() : rule.period();
	}

	/** Surcharge d'une règle : chaque champ absent garde la valeur par défaut de la règle. */
	public record Limit(@Positive @Nullable Long capacity, @Nullable Duration period) {

		public Limit {
			if (period != null && (period.isZero() || period.isNegative())) {
				throw new IllegalArgumentException("La période d'une limite doit être strictement positive");
			}
		}
	}

}
