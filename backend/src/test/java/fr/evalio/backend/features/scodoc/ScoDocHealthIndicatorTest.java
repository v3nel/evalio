package fr.evalio.backend.features.scodoc;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ScoDocHealthIndicatorTest {

	private final ScoDocAuth auth = mock(ScoDocAuth.class);
	private final ScoDocHealthIndicator indicator = new ScoDocHealthIndicator(auth);

	@Test
	void isUnknownWhenServiceAccountIsNotConfigured() {
		given(auth.isConfigured()).willReturn(false);

		assertThat(indicator.health().getStatus()).isEqualTo(Status.UNKNOWN);
		verify(auth, never()).token();
	}

	@Test
	void isUpWhenATokenIsAvailable() {
		given(auth.isConfigured()).willReturn(true);
		given(auth.token()).willReturn("jwt-secret");

		Health health = indicator.health();

		assertThat(health.getStatus()).isEqualTo(Status.UP);
		assertThat(health.getDetails()).isEmpty();
	}

	@Test
	void isDownWithoutSensitiveDetailsWhenTokenCannotBeObtained() {
		given(auth.isConfigured()).willReturn(true);
		given(auth.token()).willThrow(new ScoDocUnavailableException("ScoDoc est indisponible (HTTP 503)"));

		Health health = indicator.health();

		assertThat(health.getStatus()).isEqualTo(Status.DOWN);
		assertThat(health.getDetails()).containsOnlyKeys("error")
			.containsEntry("error", "ScoDocUnavailableException");
	}

}
