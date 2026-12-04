package fr.evalio.backend.features.scodoc;

import java.util.concurrent.locks.ReentrantLock;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.scodoc.dto.TokenDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Obtention et cache du jeton JWT ScoDoc ({@code POST /ScoDoc/api/tokens}, authentification Basic
 * avec le compte de service).
 * <p>
 * Le jeton est demandé une seule fois puis réutilisé jusqu'à ce que ScoDoc le refuse (401) :
 * {@link ScoDocAuthInterceptor} appelle alors {@link #refresh(String)}. Ni le jeton ni le mot de
 * passe ne sont jamais journalisés.
 */
@Component
public class ScoDocAuth {

	static final String TOKEN_PATH = "/ScoDoc/api/tokens";

	private static final Logger log = LoggerFactory.getLogger(ScoDocAuth.class);

	/** Client SANS l'intercepteur Bearer : il s'authentifie en Basic. */
	private final RestClient tokenClient;
	private final boolean configured;
	private final ReentrantLock lock = new ReentrantLock();
	private volatile String cachedToken;

	public ScoDocAuth(RestClient.Builder builder, EvalioProperties props) {
		EvalioProperties.Scodoc scodoc = props.scodoc();
		this.configured = scodoc.hasCredentials();
		RestClient.Builder tokenBuilder = builder.clone()
			.baseUrl(ScoDocClientConfig.rootUrl(scodoc))
			.requestFactory(ScoDocClientConfig.requestFactory(scodoc))
			.defaultStatusHandler(HttpStatusCode::isError, ScoDocErrors::throwForStatus);
		if (configured) {
			tokenBuilder.defaultHeaders(headers -> headers.setBasicAuth(scodoc.username(), scodoc.password()));
		}
		this.tokenClient = tokenBuilder.build();
	}

	/** Vrai si le compte de service ScoDoc (username / password) est configuré. */
	public boolean isConfigured() {
		return configured;
	}

	/** Renvoie le jeton en cache, ou en demande un. */
	public String token() {
		String token = cachedToken;
		if (token != null) {
			return token;
		}
		lock.lock();
		try {
			if (cachedToken == null) {
				cachedToken = fetchToken();
			}
			return cachedToken;
		}
		finally {
			lock.unlock();
		}
	}

	/** Oublie le jeton (appelé après un 401) et en redemande un. */
	public String refresh() {
		lock.lock();
		try {
			cachedToken = null;
			cachedToken = fetchToken();
			return cachedToken;
		}
		finally {
			lock.unlock();
		}
	}

	/**
	 * Renouvelle le jeton refusé par ScoDoc, sauf si un autre thread l'a déjà fait entre-temps : des
	 * appels concurrents qui reçoivent tous un 401 ne déclenchent qu'un seul renouvellement.
	 */
	String refresh(String rejectedToken) {
		lock.lock();
		try {
			String current = cachedToken;
			if (current != null && !current.equals(rejectedToken)) {
				return current;
			}
			return refresh();
		}
		finally {
			lock.unlock();
		}
	}

	/** Oublie le jeton en cache sans en redemander (tests, rotation des identifiants). */
	void clear() {
		lock.lock();
		try {
			cachedToken = null;
		}
		finally {
			lock.unlock();
		}
	}

	private String fetchToken() {
		if (!configured) {
			throw new ScoDocPermissionException(
					"Identifiants ScoDoc non configurés (EVALIO_SCODOC_USERNAME / EVALIO_SCODOC_PASSWORD)");
		}
		TokenDto response;
		try {
			response = tokenClient.post().uri(TOKEN_PATH).retrieve().body(TokenDto.class);
		}
		catch (ScoDocException ex) {
			throw ex;
		}
		catch (RestClientException ex) {
			throw ScoDocErrors.translate(ex);
		}
		if (response == null || response.token() == null || response.token().isBlank()) {
			throw new ScoDocException("ScoDoc n'a pas renvoyé de jeton");
		}
		log.info("Nouveau jeton ScoDoc obtenu");
		return response.token();
	}

}
