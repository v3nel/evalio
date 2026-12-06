package fr.evalio.backend.features.auth.cas;

import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

class CasSessionMappingStorageTest {

	private final CasSessionMappingStorage storage = new CasSessionMappingStorage();

	@Test
	void findsTheSessionByTicketEvenAfterItsIdChanged() {
		MockHttpSession session = new MockHttpSession();
		storage.addSessionById("ST-1", session);

		session.changeSessionId();

		assertThat(storage.removeSessionByMappingId("ST-1")).isSameAs(session);
		assertThat(storage.size()).isZero();
	}

	@Test
	void forgetsTheTicketWhenTheSessionIsDestroyedAfterAnIdChange() {
		MockHttpSession session = new MockHttpSession();
		storage.addSessionById("ST-1", session);
		session.changeSessionId();

		storage.sessionDestroyed(new HttpSessionEvent(session));

		assertThat(storage.size()).isZero();
		assertThat(storage.removeSessionByMappingId("ST-1")).isNull();
	}

	@Test
	void aNewTicketForTheSameSessionReplacesThePreviousOne() {
		MockHttpSession session = new MockHttpSession();
		storage.addSessionById("ST-1", session);
		storage.addSessionById("ST-2", session);

		assertThat(storage.size()).isEqualTo(1);
		assertThat(storage.removeSessionByMappingId("ST-2")).isSameAs(session);
	}

	@Test
	void removesBySessionId() {
		MockHttpSession session = new MockHttpSession();
		storage.addSessionById("ST-1", session);

		storage.removeBySessionById(session.getId());

		assertThat(storage.size()).isZero();
	}

	@Test
	void forgetRemovesTheEntryBeforeALocalLogout() {
		MockHttpSession session = new MockHttpSession();
		storage.addSessionById("ST-1", session);
		session.changeSessionId();

		storage.forget(session);

		assertThat(storage.size()).isZero();
	}

	@Test
	void forgetIgnoresAnAlreadyInvalidatedSession() {
		MockHttpSession session = new MockHttpSession();
		session.invalidate();

		storage.forget(session);

		assertThat(storage.size()).isZero();
	}

}
