package fr.evalio.backend.common.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Arrays;

import fr.evalio.backend.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Durcissement vérifié par de vraies requêtes HTTP sur Tomcat (MockMvc ne traverse ni le conteneur ni ses
 * en-têtes) : pas d'en-tête {@code Server}, 413 au-delà de 64 Ko ({@code Content-Length} déclaré, ou corps « chunked » lu par une route de test publique), limitation
 * de débit du login CAS public, et IP du client lue dans {@code X-Forwarded-For} comme en prod.
 *
 * <p>
 * Le CAS est activé pour que la route {@code /api/auth/cas/login} existe vraiment (302 vers l'ENT). La stratégie
 * d'en-têtes de proxy ({@code native}, RemoteIpValve de Tomcat) est celle du profil {@code prod} : le client de test
 * se connecte depuis 127.0.0.1, un proxy interne de confiance, comme Caddy sur le réseau Docker.
 */
@Import({ TestcontainersConfiguration.class, HardeningIT.EchoConfiguration.class })
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"management.server.port=0",
				"evalio.cas.enabled=true",
				"evalio.rate-limit.limits.cas-login.capacity=20",
				"evalio.rate-limit.limits.cas-login.period=1m",
				"server.forward-headers-strategy=native"
		})
@ActiveProfiles("test")
class HardeningIT {

	private static final int LIMIT = 64 * 1024;

	@LocalServerPort
	private int port;

	private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
		return client.send(request, BodyHandlers.ofString());
	}

	private static byte[] json(int size) {
		byte[] body = new byte[size];
		Arrays.fill(body, (byte) ' ');
		body[0] = '{';
		body[size - 1] = '}';
		return body;
	}

	private HttpRequest.Builder patchSettings() {
		return HttpRequest.newBuilder(uri("/api/me/settings")).header("Content-Type", "application/json");
	}

	@Test
	void noServerVersionIsAnnounced() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/me")).GET().build());

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.headers().map()).doesNotContainKey("server").doesNotContainKey("x-powered-by");
		assertThat(response.headers().allValues("Server")).isEmpty();
	}

	@Test
	void noWhitelabelErrorPage() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/does-not-exist")).GET().build());

		assertThat(response.body()).doesNotContain("Whitelabel").doesNotContain("Apache Tomcat");
		assertThat(response.headers().allValues("Server")).isEmpty();
	}

	@Test
	void bodyOver64KbGives413ProblemDetail() throws Exception {
		HttpResponse<String> response = send(
				patchSettings().method("PATCH", BodyPublishers.ofByteArray(json(LIMIT + 1))).build());

		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("application/problem+json"));
		assertThat(response.body()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"").contains("\"status\":413");
		assertThat(response.headers().allValues("Server")).isEmpty();
	}

	@Test
	void muchLargerBodyAlsoGives413() throws Exception {
		HttpResponse<String> response = send(
				patchSettings().method("PATCH", BodyPublishers.ofByteArray(json(2 * 1024 * 1024))).build());

		assertThat(response.statusCode()).isEqualTo(413);
	}

	@Test
	void chunkedBodyOver64KbGives413() throws Exception {
		// Sans Content-Length : seul le comptage à la lecture peut l'arrêter. L'écho lit le corps (route de test).
		byte[] big = json(LIMIT * 3);
		HttpResponse<String> response = send(echo()
			.POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(big)))
			.build());

		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.body()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
		assertThat(response.headers().allValues("Server")).isEmpty();
	}

	@Test
	void chunkedBodyUnderTheLimitIsRead() throws Exception {
		byte[] small = "{\"a\":\"b\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
		HttpResponse<String> response = send(echo()
			.POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(small)))
			.build());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"a\":\"b\"");
	}

	private HttpRequest.Builder echo() {
		return HttpRequest.newBuilder(uri("/hardening-test/echo")).header("Content-Type", "application/json");
	}

	@Test
	void bodyUpToTheLimitIsNotRejectedForItsSize() throws Exception {
		// Anonyme : 401 (ou 403 CSRF) selon la chaîne, mais pas 413.
		HttpResponse<String> exactly = send(
				patchSettings().method("PATCH", BodyPublishers.ofByteArray(json(LIMIT))).build());
		HttpResponse<String> small = send(patchSettings().method("PATCH", BodyPublishers.ofString("{}")).build());

		assertThat(exactly.statusCode()).isIn(401, 403);
		assertThat(small.statusCode()).isIn(401, 403);
	}

	@Test
	void casLoginIsLimitedPerClientIpTakenFromXForwardedFor() throws Exception {
		for (int i = 0; i < 20; i++) {
			assertThat(login("198.51.100.10").statusCode()).as("requête %d", i + 1).isEqualTo(302);
		}

		HttpResponse<String> limited = login("198.51.100.10");
		assertThat(limited.statusCode()).isEqualTo(429);
		assertThat(limited.headers().firstValue("Retry-After")).isPresent();
		assertThat(limited.body()).contains("\"code\":\"RATE_LIMITED\"");
		// Un autre client, derrière le même proxy, a son propre seau.
		assertThat(login("198.51.100.11").statusCode()).isEqualTo(302);
	}

	@Test
	void theStandardForwardedHeaderCannotChangeTheBucket() throws Exception {
		// Caddy n'écrase que X-Forwarded-* : l'API ne doit lire que ceux-là (RemoteIpValve ignore l'en-tête Forwarded standard).
		for (int i = 0; i < 20; i++) {
			HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/auth/cas/login"))
				.header("X-Forwarded-For", "198.51.100.30")
				.header("Forwarded", "for=203.0.113." + (i + 1))
				.GET()
				.build());
			assertThat(response.statusCode()).isEqualTo(302);
		}

		HttpResponse<String> limited = send(HttpRequest.newBuilder(uri("/api/auth/cas/login"))
			.header("X-Forwarded-For", "198.51.100.30")
			.header("Forwarded", "for=203.0.113.250")
			.GET()
			.build());

		assertThat(limited.statusCode()).isEqualTo(429);
	}

	private HttpResponse<String> login(String clientIp) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(uri("/api/auth/cas/login"))
			.header("X-Forwarded-For", clientIp)
			.GET()
			.build());
	}

	/** Route de test publique (chaîne dédiée, sans CSRF) qui lit le corps : elle atteint la lecture que Security bloque. */
	@TestConfiguration(proxyBeanMethods = false)
	static class EchoConfiguration {

		@Bean
		@Order(0)
		SecurityFilterChain hardeningTestChain(HttpSecurity http) {
			http.securityMatcher("/hardening-test/**")
				.authorizeHttpRequests(a -> a.anyRequest().permitAll())
				.csrf(AbstractHttpConfigurer::disable);
			return http.build();
		}

		@Bean
		EchoController echoController() {
			return new EchoController();
		}

	}

	@RestController
	static class EchoController {

		@PostMapping("/hardening-test/echo")
		Map<String, Object> echo(@RequestBody Map<String, Object> body) {
			return body;
		}

	}

}
