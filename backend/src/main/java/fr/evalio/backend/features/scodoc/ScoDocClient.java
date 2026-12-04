package fr.evalio.backend.features.scodoc;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Client en lecture seule de l'API ScoDoc 9 (https://scodoc.org/ScoDoc9API/). Toutes les routes
 * sont des {@code GET}, relatives à l'URL départementale {@code {base}/ScoDoc/{dept}/api}.
 * <p>
 * Robustesse :
 * <ul>
 * <li>au plus {@value #MAX_CONCURRENT_CALLS} appels simultanés vers ScoDoc (sémaphore) ;</li>
 * <li>{@value #MAX_ATTEMPTS} tentatives au total, avec backoff exponentiel, sur
 * {@link ScoDocUnavailableException} (5xx, 429, erreur réseau, timeout) ; jamais sur 403 / 404 ;</li>
 * <li>les erreurs sont traduites en {@link ScoDocException} sans donnée personnelle.</li>
 * </ul>
 * Les URI sont toujours écrites sous forme de gabarit ({@code /etudiants/nip/{nip}}) : la valeur
 * n'apparaît ni dans les logs ni dans le tag {@code uri} de la métrique {@code http.client.requests}.
 */
@Component
public class ScoDocClient {

	static final int MAX_ATTEMPTS = 3;
	static final int MAX_CONCURRENT_CALLS = 4;
	static final Duration DEFAULT_INITIAL_BACKOFF = Duration.ofMillis(500);

	/** Inscrits seulement (ni démissionnaires {@code D}, ni défaillants {@code DEF}). */
	private static final String ETAT_INSCRIT = "I";

	private static final Logger log = LoggerFactory.getLogger(ScoDocClient.class);

	private final RestClient restClient;
	private final Duration initialBackoff;
	private final Semaphore permits = new Semaphore(MAX_CONCURRENT_CALLS, true);

	@Autowired
	public ScoDocClient(@Qualifier(ScoDocClientConfig.SCODOC_REST_CLIENT) RestClient restClient) {
		this(restClient, DEFAULT_INITIAL_BACKOFF);
	}

	ScoDocClient(RestClient restClient, Duration initialBackoff) {
		this.restClient = restClient;
		this.initialBackoff = initialBackoff;
	}

	/**
	 * Formsemestres du département contenant la date du jour.
	 * <p>
	 * {@code GET /formsemestres_courants} (forme départementale de
	 * {@code /departement/{acronym}/formsemestres_courants}). Le paramètre {@code etat} de
	 * {@code /formsemestres/query} désigne le verrouillage (0/1), pas le semestre « courant ».
	 */
	public List<FormSemestreDto> formsemestresCourants() {
		return list("GET /formsemestres_courants", () -> restClient.get()
			.uri("/formsemestres_courants")
			.retrieve()
			.body(FormSemestreDto[].class));
	}

	/** {@code GET /formsemestre/{formsemestre_id}}. */
	public FormSemestreDto formsemestre(long formsemestreId) {
		return required("GET /formsemestre/{id}", () -> restClient.get()
			.uri("/formsemestre/{id}", formsemestreId)
			.retrieve()
			.body(FormSemestreDto.class));
	}

	/** {@code GET /formsemestre/{formsemestre_id}/programme} : UE, ressources et SAÉ du semestre. */
	public ProgrammeDto programme(long formsemestreId) {
		return required("GET /formsemestre/{id}/programme", () -> restClient.get()
			.uri("/formsemestre/{id}/programme", formsemestreId)
			.retrieve()
			.body(ProgrammeDto.class));
	}

	/** {@code GET /formsemestre/{formsemestre_id}/etudiants/query?etat=I} : inscrits seulement. */
	public List<EtudiantDto> etudiants(long formsemestreId) {
		return list("GET /formsemestre/{id}/etudiants/query?etat=I", () -> restClient.get()
			.uri("/formsemestre/{id}/etudiants/query?etat={etat}", formsemestreId, ETAT_INSCRIT)
			.retrieve()
			.body(EtudiantDto[].class));
	}

	/**
	 * {@code GET /etudiant/etudid/{etudid}/formsemestre/{formsemestre_id}/bulletin}, version par
	 * défaut ({@code selectedevals} : seulement les évaluations que le département publie).
	 */
	public BulletinDto bulletin(long etudid, long formsemestreId) {
		return required("GET /etudiant/etudid/{etudid}/formsemestre/{id}/bulletin", () -> restClient.get()
			.uri("/etudiant/etudid/{etudid}/formsemestre/{id}/bulletin", etudid, formsemestreId)
			.retrieve()
			.body(BulletinDto.class));
	}

	/**
	 * Étudiant du département par code NIP.
	 * <p>
	 * Utilise {@code GET /etudiants/nip/{nip}} (liste vide si inconnu) plutôt que
	 * {@code /etudiant/nip/{nip}} : ce dernier répond 404 aussi bien pour un NIP inconnu que pour
	 * un paramètre invalide, ce qui ne permet pas de conclure « étudiant inexistant ».
	 */
	public Optional<EtudiantDto> etudiantByNip(String nip) {
		if (nip == null || nip.isBlank()) {
			throw new IllegalArgumentException("Le NIP est obligatoire");
		}
		List<EtudiantDto> found = list("GET /etudiants/nip/{nip}", () -> restClient.get()
			.uri("/etudiants/nip/{nip}", nip.strip())
			.retrieve()
			.body(EtudiantDto[].class));
		if (found.size() > 1) {
			log.warn("ScoDoc renvoie {} étudiants pour un même NIP, le premier est retenu", found.size());
		}
		return found.stream().findFirst();
	}

	private <T> List<T> list(String route, Supplier<T[]> request) {
		T[] body = call(route, request);
		return (body == null) ? List.of() : List.copyOf(Arrays.asList(body));
	}

	private <T> T required(String route, Supplier<T> request) {
		T body = call(route, request);
		if (body == null) {
			throw new ScoDocException("Réponse ScoDoc vide");
		}
		return body;
	}

	/**
	 * Exécute l'appel avec au plus {@value #MAX_ATTEMPTS} tentatives. Seule une
	 * {@link ScoDocUnavailableException} est rejouée. Boucle explicite plutôt que {@code @Retryable} :
	 * les méthodes publiques passent toutes par ici, et une auto-invocation ne traverserait pas le
	 * proxy Spring.
	 */
	private <T> T call(String route, Supplier<T> request) {
		Duration backoff = initialBackoff;
		for (int attempt = 1;; attempt++) {
			try {
				return withPermit(request);
			}
			catch (ScoDocUnavailableException ex) {
				if (attempt >= MAX_ATTEMPTS) {
					log.error("Appel ScoDoc {} abandonné après {} tentatives : {}", route, attempt, ex.getMessage());
					throw ex;
				}
				log.warn("Appel ScoDoc {} en échec (tentative {}/{}) : {} ; nouvel essai dans {} ms", route,
						attempt, MAX_ATTEMPTS, ex.getMessage(), backoff.toMillis());
				pause(backoff, ex);
				backoff = backoff.multipliedBy(2);
			}
		}
	}

	/** Un appel HTTP (jeton éventuel compris) occupe un des {@value #MAX_CONCURRENT_CALLS} permis. */
	private <T> T withPermit(Supplier<T> request) {
		try {
			permits.acquire();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ScoDocException("Appel ScoDoc interrompu", ex);
		}
		try {
			return request.get();
		}
		catch (ScoDocException ex) {
			throw ex;
		}
		catch (RestClientException ex) {
			throw ScoDocErrors.translate(ex);
		}
		finally {
			permits.release();
		}
	}

	private static void pause(Duration backoff, ScoDocUnavailableException cause) {
		try {
			Thread.sleep(backoff);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw cause;
		}
	}

}
