package fr.evalio.backend.common.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

class SessionMaxAgeFilterTest {

	@Test
	void invalidatesSessionOlderThan8h() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MockFilterChain chain = new MockFilterChain();

		filterAt(createdAt(session).plus(Duration.ofHours(8)).plusSeconds(1))
			.doFilter(requestWith(session), new MockHttpServletResponse(), chain);

		assertThat(session.isInvalid()).isTrue();
		// La requête continue (en anonyme) : c'est la chaîne de sécurité qui répondra 401 si besoin.
		assertThat(chain.getRequest()).isNotNull();
	}

	@Test
	void keepsSessionUpTo8h() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MockFilterChain chain = new MockFilterChain();

		filterAt(createdAt(session).plus(Duration.ofHours(8)))
			.doFilter(requestWith(session), new MockHttpServletResponse(), chain);

		assertThat(session.isInvalid()).isFalse();
		assertThat(chain.getRequest()).isNotNull();
	}

	@Test
	void requestWithoutSessionPassesThroughWithoutCreatingOne() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		MockFilterChain chain = new MockFilterChain();

		filterAt(Instant.now()).doFilter(request, new MockHttpServletResponse(), chain);

		assertThat(request.getSession(false)).isNull();
		assertThat(chain.getRequest()).isSameAs(request);
	}

	private static SessionMaxAgeFilter filterAt(Instant now) {
		return new SessionMaxAgeFilter(Clock.fixed(now, ZoneOffset.UTC));
	}

	private static Instant createdAt(MockHttpSession session) {
		return Instant.ofEpochMilli(session.getCreationTime());
	}

	private static MockHttpServletRequest requestWith(MockHttpSession session) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setSession(session);
		return request;
	}

}
