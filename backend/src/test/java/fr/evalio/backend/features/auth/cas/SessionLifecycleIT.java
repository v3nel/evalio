package fr.evalio.backend.features.auth.cas;

import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.apereo.cas.client.validation.AssertionImpl;
import org.apereo.cas.client.validation.TicketValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Cycle de vie de la session dans un vrai Tomcat (port aléatoire) : contrairement à MockMvc, l'invalidation d'une
 * session y déclenche les {@code HttpSessionListener}. On vérifie ainsi que déconnexion, inactivité et durée maximale
 * ferment la session <em>et</em> libèrent le stockage du Single Logout CAS et le registre des sessions.
 */
@Import({ TestcontainersConfiguration.class, CasLoginIT.WhoAmIController.class,
		SessionLifecycleIT.SessionTestController.class, SessionLifecycleIT.MutableClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"evalio.cas.enabled=true",
		"evalio.cas.server-url=https://cas.example.org/cas",
		"evalio.cas.service-url=https://evalio.example.org/login/cas"
})
@ActiveProfiles("test")
class SessionLifecycleIT {

	@LocalServerPort
	private int port;

	@MockitoBean
	private TicketValidator ticketValidator;

	@Autowired
	private CasSessionMappingStorage sessionMappingStorage;

	@Autowired
	private SessionRegistry sessionRegistry;

	@Autowired
	private MutableClock clock;

	private final HttpClient http = HttpClient.newHttpClient();

	private final Map<String, String> cookies = new LinkedHashMap<>();

	@AfterEach
	void resetClock() {
		clock.reset();
	}

	@Test
	void sessionTimeoutIsThirtyMinutesOfInactivity() throws Exception {
		login("ST-10-dGltZW91dA", "timeout");

		assertThat(get("/api/test/session/max-inactive-interval").body()).isEqualTo("1800");
	}

	@Test
	void logoutClosesTheSessionAndReleasesCasMappingAndRegistry() throws Exception {
		int before = sessionMappingStorage.size();
		login("ST-11-bG9nb3V0", "logout");
		assertThat(sessionMappingStorage.size()).isEqualTo(before + 1);
		assertThat(principalNames()).contains(LogHashes.shortSha256("logout"));
		String xsrf = fetchCsrfToken();

		HttpResponse<String> logout = send(HttpRequest.newBuilder(uri("/api/auth/logout"))
			.POST(HttpRequest.BodyPublishers.noBody())
			.header("X-XSRF-TOKEN", xsrf));

		assertThat(logout.statusCode()).isEqualTo(204);
		assertThat(logout.body()).isEmpty();
		assertThat(logout.headers().firstValue(CasLogoutHandler.LOGOUT_URL_HEADER)).hasValue(
				"https://cas.example.org/cas/logout?service=https%3A%2F%2Fevalio.example.org%2F");
		assertThat(cookies).doesNotContainKeys("EVALIO_SESSION", "XSRF-TOKEN");
		assertThat(sessionMappingStorage.size()).isEqualTo(before);
		assertThat(principalNames()).doesNotContain(LogHashes.shortSha256("logout"));
	}

	@Test
	void logoutWithoutCsrfTokenIsRefusedAndKeepsTheSession() throws Exception {
		String sessionCookie = login("ST-12-bm8tY3NyZg", "nocsrf");

		HttpResponse<String> logout = send(HttpRequest.newBuilder(uri("/api/auth/logout"))
			.POST(HttpRequest.BodyPublishers.noBody()));

		assertThat(logout.statusCode()).isEqualTo(403);
		assertThat(cookies).containsEntry("EVALIO_SESSION", sessionCookie);
		assertThat(get(CasLoginIT.WHOAMI).statusCode()).isEqualTo(200);
	}

	@Test
	void inactiveSessionExpiresAndReleasesCasMapping() throws Exception {
		int before = sessionMappingStorage.size();
		login("ST-13-aW5hY3RpdmU", "inactive");
		// Délai d'inactivité raccourci à 1 s pour cette session (la configuration Tomcat est en minutes).
		assertThat(get("/api/test/session/short-timeout").statusCode()).isEqualTo(200);

		Thread.sleep(2_500);

		assertThat(get(CasLoginIT.WHOAMI).statusCode()).isEqualTo(401);
		assertThat(sessionMappingStorage.size()).isEqualTo(before);
	}

	@Test
	void sessionOlderThanEightHoursIsClosedEvenIfActive() throws Exception {
		int before = sessionMappingStorage.size();
		login("ST-14-bWF4LWFnZQ", "maxage");
		clock.advance(Duration.ofHours(7));
		assertThat(get(CasLoginIT.WHOAMI).statusCode()).isEqualTo(200);

		clock.advance(Duration.ofHours(1).plusMinutes(1));

		assertThat(get(CasLoginIT.WHOAMI).statusCode()).isEqualTo(401);
		assertThat(sessionMappingStorage.size()).isEqualTo(before);
	}

	/** Login CAS complet ; renvoie la valeur du cookie de session obtenu. */
	private String login(String ticket, String casUid) throws Exception {
		when(ticketValidator.validate(eq(ticket), anyString())).thenReturn(new AssertionImpl(casUid));
		assertThat(get("/api/auth/cas/login?redirect=/").statusCode()).isEqualTo(302);
		HttpResponse<String> callback = get("/login/cas?ticket=" + ticket);
		assertThat(callback.statusCode()).isEqualTo(302);
		assertThat(callback.headers().firstValue("Location")).hasValue("/");
		assertThat(get(CasLoginIT.WHOAMI).statusCode()).isEqualTo(200);
		return cookies.get("EVALIO_SESSION");
	}

	/** Empreintes des cas_uid ayant une session active (le principal ne contient pas le cas_uid en clair). */
	private List<String> principalNames() {
		return sessionRegistry.getAllPrincipals()
			.stream()
			.filter(p -> !sessionRegistry.getAllSessions(p, false).isEmpty())
			.map(p -> ((EvalioPrincipal) p).casUidHash())
			.toList();
	}

	private String fetchCsrfToken() throws Exception {
		assertThat(get("/api/auth/csrf").statusCode()).isEqualTo(204);
		String token = cookies.get("XSRF-TOKEN");
		assertThat(token).isNotBlank();
		return token;
	}

	private HttpResponse<String> get(String path) throws Exception {
		return send(HttpRequest.newBuilder(uri(path)).GET());
	}

	/** Petit « navigateur » : envoie les cookies connus, applique les Set-Cookie (Max-Age=0 → suppression). */
	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		if (!cookies.isEmpty()) {
			request.header("Cookie", cookies.entrySet()
				.stream()
				.map(c -> c.getKey() + "=" + c.getValue())
				.collect(Collectors.joining("; ")));
		}
		HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
		for (String header : response.headers().allValues("Set-Cookie")) {
			for (HttpCookie cookie : HttpCookie.parse(header)) {
				if (cookie.getMaxAge() == 0 || cookie.getValue().isEmpty()) {
					cookies.remove(cookie.getName());
				}
				else {
					cookies.put(cookie.getName(), cookie.getValue());
				}
			}
		}
		return response;
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	@RestController
	static class SessionTestController {

		@GetMapping("/api/test/session/max-inactive-interval")
		int maxInactiveInterval(HttpServletRequest request) {
			return request.getSession(false).getMaxInactiveInterval();
		}

		@GetMapping("/api/test/session/short-timeout")
		void shortTimeout(HttpServletRequest request) {
			request.getSession(false).setMaxInactiveInterval(1);
		}

	}

	@TestConfiguration(proxyBeanMethods = false)
	static class MutableClockConfig {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock();
		}

	}

	/** Horloge réelle décalée d'un offset réglable : les sessions Tomcat sont datées avec l'heure système. */
	static final class MutableClock extends Clock {

		private volatile Duration offset = Duration.ZERO;

		void advance(Duration duration) {
			offset = offset.plus(duration);
		}

		void reset() {
			offset = Duration.ZERO;
		}

		@Override
		public ZoneId getZone() {
			return TimeConfig.PARIS_ZONE;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Instant instant() {
			return Instant.now().plus(offset);
		}

	}

}
