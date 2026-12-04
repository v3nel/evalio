package fr.evalio.backend.features.scodoc;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.github.tomakehurst.wiremock.client.BasicCredentials;
import com.github.tomakehurst.wiremock.http.RequestMethod;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.wiremock.spring.EnableWireMock;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(
		classes = ScoDocClientTest.Config.class,
		properties = {
				"evalio.scodoc.base-url=${wiremock.server.baseUrl}",
				"evalio.scodoc.dept=INFO",
				"evalio.scodoc.username=svc-evalio",
				"evalio.scodoc.password=secret-de-test",
				"evalio.scodoc.read-timeout=500ms"
		})
@ActiveProfiles("test")
@EnableWireMock
class ScoDocClientTest {

	private static final String TOKEN_URL = "/ScoDoc/api/tokens";
	private static final String API = "/ScoDoc/INFO/api";

	@Autowired
	private ScoDocClient client;

	@Autowired
	private ScoDocAuth auth;

	@Autowired
	private ScoDocHealthIndicator healthIndicator;

	@Autowired
	private MeterRegistry meterRegistry;

	@BeforeEach
	void forgetCachedToken() {
		// Le contexte (et donc le jeton en cache) est partagé entre les tests ; les stubs WireMock,
		// eux, sont réinitialisés après chaque test.
		auth.clear();
	}

	@Test
	void fetchesTokenOnceAndReusesIt() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/42").willReturn(okJson(formsemestreJson(42))));

		client.formsemestre(42);
		client.formsemestre(42);
		FormSemestreDto formsemestre = client.formsemestre(42);

		assertThat(formsemestre.id()).isEqualTo(42);
		verify(1, postRequestedFor(urlEqualTo(TOKEN_URL))
			.withBasicAuth(new BasicCredentials("svc-evalio", "secret-de-test")));
		verify(3, getRequestedFor(urlEqualTo(API + "/formsemestre/42"))
			.withHeader("Authorization", equalTo("Bearer t1")));
	}

	@Test
	void refreshesTokenOnceOn401() {
		stubFor(post(TOKEN_URL).inScenario("jeton")
			.whenScenarioStateIs(STARTED)
			.willReturn(okJson("{\"token\":\"expire\"}"))
			.willSetStateTo("renouvele"));
		stubFor(post(TOKEN_URL).inScenario("jeton")
			.whenScenarioStateIs("renouvele")
			.willReturn(okJson("{\"token\":\"t2\"}")));
		stubFor(get(API + "/formsemestre/7")
			.withHeader("Authorization", equalTo("Bearer expire"))
			.willReturn(aResponse().withStatus(401)));
		stubFor(get(API + "/formsemestre/7")
			.withHeader("Authorization", equalTo("Bearer t2"))
			.willReturn(okJson(formsemestreJson(7))));

		assertThat(client.formsemestre(7).id()).isEqualTo(7);
		assertThat(client.formsemestre(7).id()).isEqualTo(7);

		verify(2, postRequestedFor(urlEqualTo(TOKEN_URL)));
		verify(1, getRequestedFor(urlEqualTo(API + "/formsemestre/7"))
			.withHeader("Authorization", equalTo("Bearer expire")));
		verify(2, getRequestedFor(urlEqualTo(API + "/formsemestre/7"))
			.withHeader("Authorization", equalTo("Bearer t2")));
	}

	@Test
	void doesNotRefreshTokenMoreThanOnceWhenScoDocKeepsAnswering401() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"refuse\"}")));
		stubFor(get(API + "/formsemestre/7").willReturn(aResponse().withStatus(401)));

		assertThatThrownBy(() -> client.formsemestre(7)).isInstanceOf(ScoDocPermissionException.class);

		verify(2, postRequestedFor(urlEqualTo(TOKEN_URL)));
		verify(2, getRequestedFor(urlEqualTo(API + "/formsemestre/7")));
	}

	@Test
	void parsesSampleBulletin() throws Exception {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/etudiant/etudid/1/formsemestre/1/bulletin")
			.willReturn(okJson(new ClassPathResource("scodoc/sample_bulletin.json")
				.getContentAsString(StandardCharsets.UTF_8))));

		BulletinDto bulletin = client.bulletin(1, 1);

		assertThat(bulletin.publie()).isTrue();
		assertThat(bulletin.etudiant().id()).isEqualTo(1);
		assertThat(bulletin.etudiant().codeNip()).isEqualTo("1");
		assertThat(bulletin.ues()).containsOnlyKeys("RT1.1", "RT2.1", "RT3.1");
		assertThat(bulletin.ressources()).containsKey("R101");
		assertThat(bulletin.saes()).containsKey("SAE11");
		assertThat(bulletin.semestre().notes().value()).isEqualTo("05.31");
	}

	@Test
	void retriesThreeTimesOn500ThenFails() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/1/programme").willReturn(aResponse().withStatus(500)));

		assertThatThrownBy(() -> client.programme(1))
			.isExactlyInstanceOf(ScoDocUnavailableException.class)
			.hasMessageContaining("500");

		verify(ScoDocClient.MAX_ATTEMPTS, getRequestedFor(urlEqualTo(API + "/formsemestre/1/programme")));
		verify(1, postRequestedFor(urlEqualTo(TOKEN_URL)));
	}

	@Test
	void recoversWhenScoDocComesBackBeforeTheLastAttempt() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/3").inScenario("panne")
			.whenScenarioStateIs(STARTED)
			.willReturn(aResponse().withStatus(503))
			.willSetStateTo("retabli"));
		stubFor(get(API + "/formsemestre/3").inScenario("panne")
			.whenScenarioStateIs("retabli")
			.willReturn(okJson(formsemestreJson(3))));

		assertThat(client.formsemestre(3).id()).isEqualTo(3);
		verify(2, getRequestedFor(urlEqualTo(API + "/formsemestre/3")));
	}

	@Test
	void translates403To404ToDistinctExceptions() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/403").willReturn(aResponse().withStatus(403)));
		stubFor(get(API + "/formsemestre/404").willReturn(aResponse().withStatus(404)));

		assertThatThrownBy(() -> client.formsemestre(403)).isExactlyInstanceOf(ScoDocPermissionException.class);
		assertThatThrownBy(() -> client.formsemestre(404)).isExactlyInstanceOf(ScoDocNotFoundException.class);

		// jamais rejoués
		verify(1, getRequestedFor(urlEqualTo(API + "/formsemestre/403")));
		verify(1, getRequestedFor(urlEqualTo(API + "/formsemestre/404")));
	}

	@Test
	void timesOutOnSlowResponse() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/9").willReturn(okJson(formsemestreJson(9)).withFixedDelay(2_000)));

		assertThatThrownBy(() -> client.formsemestre(9))
			.isInstanceOf(ScoDocTimeoutException.class)
			.isInstanceOf(ScoDocUnavailableException.class);

		verify(ScoDocClient.MAX_ATTEMPTS, getRequestedFor(urlEqualTo(API + "/formsemestre/9")));
	}

	@Test
	void callsOnlyGetRoutesOfTheDepartmentApi() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestres_courants").willReturn(okJson("[" + formsemestreJson(1) + "]")));
		stubFor(get(API + "/formsemestre/1/programme").willReturn(okJson("""
				{"ues": [{"id": 1, "acronyme": "UE1.1", "titre": "Réaliser", "ects": 5.0}],
				 "ressources": [{"id": 10, "module_id": 100,
				   "module": {"id": 100, "code": "R1.01", "titre": "Init dev", "module_type": 2,
				              "ue_coefs": [{"ue_id": 1, "coef": 12.0}]}}],
				 "saes": [], "modules": [], "malus": []}
				""")));
		stubFor(get(urlPathEqualTo(API + "/formsemestre/1/etudiants/query"))
			.withQueryParam("etat", equalTo("I"))
			.willReturn(okJson("""
					[{"id": 5, "code_nip": "NIP5", "nom": "DUPONT", "prenom": "ALEX",
					  "civilite": "X", "date_naissance": "2005-01-01"}]
					""")));
		stubFor(get(API + "/etudiants/nip/NIP5").willReturn(okJson("""
				[{"id": 5, "code_nip": "NIP5", "nom": "DUPONT", "prenom": "ALEX",
				  "adresses": [{"email": "alex.dupont@example.org", "telephone": "0600000000"}]}]
				""")));
		stubFor(get(API + "/etudiants/nip/INCONNU").willReturn(okJson("[]")));

		List<FormSemestreDto> courants = client.formsemestresCourants();
		var programme = client.programme(1);
		List<EtudiantDto> etudiants = client.etudiants(1);
		Optional<EtudiantDto> parNip = client.etudiantByNip("NIP5");
		Optional<EtudiantDto> inconnu = client.etudiantByNip("INCONNU");

		assertThat(courants).extracting(FormSemestreDto::id).containsExactly(1L);
		assertThat(programme.ressources().getFirst().module().ueCoefs().getFirst().coef()).isEqualByComparingTo("12");
		assertThat(etudiants).extracting(EtudiantDto::codeNip).containsExactly("NIP5");
		assertThat(parNip).map(EtudiantDto::id).contains(5L);
		assertThat(inconnu).isEmpty();

		List<LoggedRequest> requests = findAll(anyRequestedFor(anyUrl()));
		assertThat(requests).filteredOn(r -> !RequestMethod.GET.equals(r.getMethod()))
			.singleElement()
			.satisfies(r -> {
				assertThat(r.getMethod()).isEqualTo(RequestMethod.POST);
				assertThat(r.getUrl()).isEqualTo(TOKEN_URL);
			});
		assertThat(requests).filteredOn(r -> RequestMethod.GET.equals(r.getMethod()))
			.hasSize(5)
			.allSatisfy(r -> assertThat(r.getUrl()).startsWith(API + "/"));
	}

	@Test
	void limitsConcurrentCallsToFour() throws Exception {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/formsemestre/5").willReturn(okJson(formsemestreJson(5)).withFixedDelay(300)));
		client.formsemestre(5); // jeton déjà en cache pour la suite

		int calls = 2 * ScoDocClient.MAX_CONCURRENT_CALLS;
		long start = System.nanoTime();
		try (ExecutorService pool = Executors.newFixedThreadPool(calls)) {
			List<Callable<FormSemestreDto>> tasks = IntStream.range(0, calls)
				.<Callable<FormSemestreDto>>mapToObj(i -> () -> client.formsemestre(5))
				.toList();
			for (Future<FormSemestreDto> result : pool.invokeAll(tasks)) {
				assertThat(result.get().id()).isEqualTo(5);
			}
		}
		Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

		// 8 appels de 300 ms avec 4 permis : au moins 2 « vagues » successives.
		assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(600));
	}

	@Test
	void recordsCallDurationsWithUriTemplatesOnly() {
		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		stubFor(get(API + "/etudiants/nip/NIP-METRIQUE").willReturn(okJson("[]")));

		client.etudiantByNip("NIP-METRIQUE");

		assertThat(meterRegistry.find("http.client.requests").timers())
			.isNotEmpty()
			.allSatisfy(timer -> assertThat(timer.getId().getTag("uri")).doesNotContain("NIP-METRIQUE"));
		assertThat(meterRegistry.find("http.client.requests").tag("uri", uri -> uri.endsWith("/etudiants/nip/{nip}"))
			.timer()).isNotNull();
	}

	@Test
	void healthIsUpWhenATokenCanBeObtainedAndDownOtherwise() {
		stubFor(post(TOKEN_URL).willReturn(aResponse().withStatus(503)));
		assertThat(healthIndicator.health().getStatus()).isEqualTo(Status.DOWN);
		assertThat(healthIndicator.health().getDetails()).doesNotContainKey("token");

		stubFor(post(TOKEN_URL).willReturn(okJson("{\"token\":\"t1\"}")));
		assertThat(healthIndicator.health().getStatus()).isEqualTo(Status.UP);
	}

	private static String formsemestreJson(long id) {
		return """
				{"id": %d, "formsemestre_id": %d, "titre": "BUT Info S1", "titre_num": "BUT Info semestre 1",
				 "semestre_id": 1, "annee_scolaire": 2025, "date_debut_iso": "2025-09-01",
				 "date_fin_iso": "2026-01-31", "etat": true, "modalite": "FI", "dept_id": 1,
				 "formation_id": 3, "parcours": [], "responsables": [12]}
				""".formatted(id, id);
	}

	@Configuration(proxyBeanMethods = false)
	@Import(ScoDocTestConfiguration.class)
	static class Config {

	}

}
