package fr.evalio.backend.common.web;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitRuleTest {

	@ParameterizedTest
	@CsvSource({
			"/api/auth/cas/login, CAS_LOGIN",
			"/api/me/search, SEARCH",
			"/api/me/search/suggestions, SEARCH",
			"/api/me/export, EXPORT",
			"/api/me/dashboard, DEFAULT",
			"/api/me, DEFAULT",
			"/api/admin/sync, DEFAULT",
			"/api/auth/csrf, DEFAULT",
			"/api, DEFAULT"
	})
	void forPathPicksMostSpecificRule(String path, RateLimitRule expected) {
		assertThat(RateLimitRule.forPath(path)).isEqualTo(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = { "/", "/login/cas", "/actuator/health", "/apix", "/assets/app.js", "/API/me/export" })
	@NullSource
	void pathsOutsideApiHaveNoRule(String path) {
		assertThat(RateLimitRule.forPath(path)).isNull();
	}

	@Test
	void aPathIsMatchedOnSegmentBoundariesOnly() {
		// /api/me/searchx n'est pas couvert par /api/me/search : c'est une route comme une autre.
		assertThat(RateLimitRule.forPath("/api/me/searchx")).isEqualTo(RateLimitRule.DEFAULT);
		assertThat(RateLimitRule.forPath("/api/me/exports")).isEqualTo(RateLimitRule.DEFAULT);
	}

	@Test
	void defaultValuesAreThoseOfTheIssue() {
		assertThat(RateLimitRule.CAS_LOGIN.capacity()).isEqualTo(20);
		assertThat(RateLimitRule.CAS_LOGIN.period()).isEqualTo(Duration.ofMinutes(1));
		assertThat(RateLimitRule.CAS_LOGIN.perIp()).isTrue();
		assertThat(RateLimitRule.SEARCH.capacity()).isEqualTo(60);
		assertThat(RateLimitRule.SEARCH.period()).isEqualTo(Duration.ofMinutes(1));
		assertThat(RateLimitRule.EXPORT.capacity()).isEqualTo(3);
		assertThat(RateLimitRule.EXPORT.period()).isEqualTo(Duration.ofHours(1));
		assertThat(RateLimitRule.DEFAULT.capacity()).isEqualTo(300);
		assertThat(RateLimitRule.DEFAULT.period()).isEqualTo(Duration.ofMinutes(1));
	}

}
