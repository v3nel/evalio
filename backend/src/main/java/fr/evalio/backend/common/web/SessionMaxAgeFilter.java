package fr.evalio.backend.common.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Durée de vie maximale d'une session : {@value #MAX_AGE_HOURS} h après sa création, elle est invalidée même si
 * l'étudiant est resté actif (le délai d'inactivité, 30 min, est porté par {@code server.servlet.session.timeout}).
 *
 * <p>
 * Placé juste après {@link RequestIdFilter} et donc avant la chaîne Spring Security : une session trop vieille est
 * invalidée avant que son contexte de sécurité soit chargé, la requête continue alors en anonyme (401 sur
 * {@code /api/**}). L'invalidation déclenche les {@code HttpSessionListener} : le registre des sessions et le
 * stockage du Single Logout CAS sont nettoyés comme pour une expiration normale.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SessionMaxAgeFilter extends OncePerRequestFilter {

	static final long MAX_AGE_HOURS = 8;

	static final Duration MAX_AGE = Duration.ofHours(MAX_AGE_HOURS);

	private static final Logger log = LoggerFactory.getLogger(SessionMaxAgeFilter.class);

	private final Clock clock;

	public SessionMaxAgeFilter(Clock clock) {
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session != null && isTooOld(session)) {
			session.invalidate();
			// Ni identifiant de session ni utilisateur dans les logs.
			log.info("Session invalidée : durée de vie maximale de {} h dépassée", MAX_AGE_HOURS);
		}
		chain.doFilter(request, response);
	}

	private boolean isTooOld(HttpSession session) {
		Instant createdAt = Instant.ofEpochMilli(session.getCreationTime());
		return clock.instant().isAfter(createdAt.plus(MAX_AGE));
	}

}
