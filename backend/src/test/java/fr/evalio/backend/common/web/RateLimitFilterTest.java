package fr.evalio.backend.common.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Le filtre appelé seul (sans Spring Security) : horloge pilotée, utilisateur posé directement dans le contexte. */
@ExtendWith(OutputCaptureExtension.class)
class RateLimitFilterTest {

	private final MutableClock clock = new MutableClock(Instant.parse("2026-11-15T10:00:00Z"));

	private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

	private final JsonMapper jsonMapper = JsonMapper.builder().addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class).build();

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = mockMvc(RateLimitProperties.defaults());
	}

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	private MockMvc mockMvc(RateLimitProperties properties) {
		RateLimitFilter filter = new RateLimitFilter(properties, clock, meters, jsonMapper);
		return MockMvcBuilders.standaloneSetup(new StubController()).addFilters(filter).build();
	}

	/** Place l'utilisateur dans le SecurityContext comme le ferait Spring Security avant ce filtre. */
	private static RequestPostProcessor asUser(UUID userId) {
		return request -> {
			EvalioPrincipal principal = EvalioPrincipal.of(userId, UUID.randomUUID(), "abcd1234", false);
			SecurityContextHolder.getContext()
				.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
						principal.authorities()));
			return request;
		};
	}

	private static RequestPostProcessor fromIp(String ip) {
		return request -> {
			request.setRemoteAddr(ip);
			return request;
		};
	}

	@Test
	void exportIsLimitedTo3PerHour() throws Exception {
		UUID user = UUID.randomUUID();

		for (int i = 0; i < 3; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/me/export").with(asUser(user)))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			// un jeton revient toutes les 20 min (3 par heure, remplissage progressif)
			.andExpect(header().string("Retry-After", "1200"))
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.status").value(429))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"))
			.andExpect(jsonPath("$.instance").value("/api/me/export"));
	}

	@Test
	void aRejectedRequestDoesNotReachTheController() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 4; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user)));
		}

		assertThat(StubController.CALLS.get()).isEqualTo(3);
	}

	@Test
	void tokensComeBackWithTime() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isTooManyRequests());

		clock.advance(Duration.ofMinutes(19));
		mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isTooManyRequests());

		clock.advance(Duration.ofMinutes(1));
		mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		mockMvc.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isTooManyRequests());
	}

	@Test
	void limitsArePerUser() throws Exception {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(a))).andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/me/export").with(asUser(a))).andExpect(status().isTooManyRequests());

		mockMvc.perform(get("/api/me/export").with(asUser(b))).andExpect(status().isOk());
	}

	@Test
	void aUserIsNotLimitedByTheIpHeSharesWithOthers() throws Exception {
		// Même IP (passerelle NAT du campus) : chaque étudiant connecté garde son propre seau.
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(get("/api/me/export").with(fromIp("10.0.0.1")).with(asUser(UUID.randomUUID())))
				.andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/me/export").with(fromIp("10.0.0.1")).with(asUser(UUID.randomUUID())))
			.andExpect(status().isOk());
	}

	@Test
	void anonymousRequestsAreLimitedPerIp() throws Exception {
		for (int i = 0; i < 20; i++) {
			mockMvc.perform(get("/api/auth/cas/login").with(fromIp("203.0.113.7"))).andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/auth/cas/login").with(fromIp("203.0.113.7")))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		mockMvc.perform(get("/api/auth/cas/login").with(fromIp("203.0.113.8"))).andExpect(status().isOk());
	}

	@Test
	void casLoginIsAlwaysKeyedByIpEvenWhenAuthenticated() throws Exception {
		for (int i = 0; i < 20; i++) {
			mockMvc.perform(get("/api/auth/cas/login").with(fromIp("203.0.113.7")).with(asUser(UUID.randomUUID())))
				.andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/auth/cas/login").with(fromIp("203.0.113.7")).with(asUser(UUID.randomUUID())))
			.andExpect(status().isTooManyRequests());
	}

	@Test
	void rulesHaveTheirOwnBuckets() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 4; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user)));
		}

		mockMvc.perform(get("/api/me/dashboard").with(asUser(user))).andExpect(status().isOk());
		mockMvc.perform(get("/api/me/search").with(asUser(user))).andExpect(status().isOk());
	}

	@Test
	void searchAndDefaultRulesUseTheirOwnCapacity() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 60; i++) {
			mockMvc.perform(get("/api/me/search").with(asUser(user))).andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/me/search").with(asUser(user))).andExpect(status().isTooManyRequests());

		for (int i = 0; i < 300; i++) {
			mockMvc.perform(get("/api/me/dashboard").with(asUser(user))).andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/me/dashboard").with(asUser(user))).andExpect(status().isTooManyRequests());
	}

	@Test
	void nonApiPathsAreNotLimited() throws Exception {
		for (int i = 0; i < 400; i++) {
			mockMvc.perform(get("/login/cas")).andExpect(status().isOk());
			mockMvc.perform(get("/assets/app.js")).andExpect(status().isOk());
		}
	}

	@Test
	void limitsComeFromTheProperties() throws Exception {
		RateLimitProperties properties = RateLimitProperties.defaults()
			.withLimit(RateLimitRule.EXPORT, 1, Duration.ofSeconds(10));
		MockMvc custom = mockMvc(properties);
		UUID user = UUID.randomUUID();

		custom.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		custom.perform(get("/api/me/export").with(asUser(user)))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "10"));
	}

	@Test
	void theFilterCanBeSwitchedOff() throws Exception {
		MockMvc off = mockMvc(new RateLimitProperties(false, 1000, Map.of()));
		UUID user = UUID.randomUUID();

		for (int i = 0; i < 10; i++) {
			off.perform(get("/api/me/export").with(asUser(user))).andExpect(status().isOk());
		}
	}

	@Test
	void rejectionsAreCountedPerRule() throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 6; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user)));
		}
		for (int i = 0; i < 21; i++) {
			mockMvc.perform(get("/api/auth/cas/login"));
		}

		assertThat(rejected("EXPORT")).isEqualTo(3.0);
		assertThat(rejected("CAS_LOGIN")).isEqualTo(1.0);
		assertThat(rejected("SEARCH")).isZero();
		assertThat(rejected("DEFAULT")).isZero();
	}

	@Test
	void rejectionLogContainsNeitherIpNorUserId(CapturedOutput output) throws Exception {
		UUID user = UUID.randomUUID();
		for (int i = 0; i < 4; i++) {
			mockMvc.perform(get("/api/me/export").with(asUser(user)));
		}
		for (int i = 0; i < 21; i++) {
			mockMvc.perform(get("/api/auth/cas/login").with(fromIp("198.51.100.23")));
		}

		assertThat(output.getAll()).contains("limitation de débit").contains("règle=EXPORT").contains("règle=CAS_LOGIN");
		assertThat(output.getAll()).doesNotContain("198.51.100.23").doesNotContain(user.toString());
	}

	private double rejected(String rule) {
		return meters.get(RateLimitFilter.REJECTED_METRIC).tag("rule", rule).counter().count();
	}

	@RestController
	static class StubController {

		static final AtomicInteger CALLS = new AtomicInteger();

		StubController() {
			CALLS.set(0);
		}

		@GetMapping({ "/api/me/export", "/api/me/search", "/api/me/dashboard", "/api/auth/cas/login", "/login/cas",
				"/assets/app.js" })
		String ok() {
			CALLS.incrementAndGet();
			return "ok";
		}

	}

	/** Horloge modifiable : Bucket4j lit le temps ici. */
	static final class MutableClock extends Clock {

		private volatile Instant now;

		MutableClock(Instant start) {
			this.now = start;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}

	}

}
