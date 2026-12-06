package fr.evalio.backend.features.auth.cas;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.apereo.cas.client.session.SessionMappingStorage;

/**
 * Associe le ticket CAS ayant ouvert une session à cette session, pour le Single Logout.
 *
 * <p>
 * Remplace le {@code HashMapBackedSessionMappingStorage} du client CAS, qui indexe les sessions par identifiant :
 * comme l'identifiant change juste après l'enregistrement ({@code changeSessionId()} contre la fixation), il ne
 * retrouverait plus l'entrée à l'expiration de la session et la garderait en mémoire indéfiniment. Ici, le ticket est
 * aussi posé en attribut de la session et l'entrée est retirée à sa destruction (ce bean est un
 * {@link HttpSessionListener}, enregistré automatiquement par Spring Boot).
 *
 * <p>
 * Stockage en mémoire : valable tant qu'Evalio tourne sur une seule instance.
 */
public class CasSessionMappingStorage implements SessionMappingStorage, HttpSessionListener {

	static final String TICKET_ATTRIBUTE = CasSessionMappingStorage.class.getName() + ".TICKET";

	private final Map<String, HttpSession> sessionsByTicket = new ConcurrentHashMap<>();

	@Override
	public void addSessionById(String mappingId, HttpSession session) {
		if (session.getAttribute(TICKET_ATTRIBUTE) instanceof String previous) {
			sessionsByTicket.remove(previous, session);
		}
		session.setAttribute(TICKET_ATTRIBUTE, mappingId);
		sessionsByTicket.put(mappingId, session);
	}

	@Override
	public void removeBySessionById(String sessionId) {
		sessionsByTicket.values().removeIf(session -> sessionId.equals(idOf(session)));
	}

	@Override
	public HttpSession removeSessionByMappingId(String mappingId) {
		return sessionsByTicket.remove(mappingId);
	}

	@Override
	public void sessionDestroyed(HttpSessionEvent event) {
		forget(event.getSession());
	}

	/**
	 * Retire l'entrée de cette session, si elle en a une. Appelé à la destruction de la session (déconnexion,
	 * inactivité, durée maximale, Single Logout) et, par {@link CasLogoutHandler}, juste avant la déconnexion locale.
	 */
	void forget(HttpSession session) {
		Object ticket;
		try {
			ticket = session.getAttribute(TICKET_ATTRIBUTE);
		}
		catch (IllegalStateException invalidated) {
			// Session déjà invalidée : son entrée a été retirée par sessionDestroyed().
			return;
		}
		if (ticket instanceof String mappingId) {
			sessionsByTicket.remove(mappingId, session);
		}
	}

	int size() {
		return sessionsByTicket.size();
	}

	private static String idOf(HttpSession session) {
		try {
			return session.getId();
		}
		catch (IllegalStateException invalidated) {
			return null;
		}
	}

}
