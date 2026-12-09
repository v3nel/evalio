package fr.evalio.backend.common.web;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitPropertiesTest {

	private static RateLimitProperties bind(Map<String, String> source) {
		return new Binder(new MapConfigurationPropertySource(source))
			.bindOrCreate("evalio.rate-limit", RateLimitProperties.class);
	}

	@Test
	void withoutSettingsTheRuleDefaultsApply() {
		RateLimitProperties properties = bind(Map.of());

		assertThat(properties.enabled()).isTrue();
		assertThat(properties.maxBuckets()).isEqualTo(100_000);
		for (RateLimitRule rule : RateLimitRule.values()) {
			assertThat(properties.capacityOf(rule)).isEqualTo(rule.capacity());
			assertThat(properties.periodOf(rule)).isEqualTo(rule.period());
		}
	}

	@Test
	void limitsAreOverridableByRuleName() {
		RateLimitProperties properties = bind(Map.of(
				"evalio.rate-limit.limits.export.capacity", "10",
				"evalio.rate-limit.limits.cas-login.period", "30s"));

		assertThat(properties.capacityOf(RateLimitRule.EXPORT)).isEqualTo(10);
		assertThat(properties.periodOf(RateLimitRule.EXPORT)).isEqualTo(Duration.ofHours(1));
		assertThat(properties.capacityOf(RateLimitRule.CAS_LOGIN)).isEqualTo(20);
		assertThat(properties.periodOf(RateLimitRule.CAS_LOGIN)).isEqualTo(Duration.ofSeconds(30));
		assertThat(properties.capacityOf(RateLimitRule.DEFAULT)).isEqualTo(300);
	}

	@Test
	void theFilterCanBeSwitchedOff() {
		assertThat(bind(Map.of("evalio.rate-limit.enabled", "false")).enabled()).isFalse();
	}

}
