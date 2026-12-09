package fr.evalio.backend.features.scodoc;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

/**
 * Ajoute {@code Authorization: Bearer <jeton>} à chaque appel ScoDoc. Si ScoDoc répond 401 (jeton
 * expiré ou révoqué), demande un nouveau jeton et rejoue la requête UNE seule fois ; un second 401
 * remonte tel quel et devient une {@link ScoDocPermissionException}.
 */
@Component
public class ScoDocAuthInterceptor implements ClientHttpRequestInterceptor {

	private static final Logger log = LoggerFactory.getLogger(ScoDocAuthInterceptor.class);

	private final ScoDocAuth auth;

	public ScoDocAuthInterceptor(ScoDocAuth auth) {
		this.auth = auth;
	}

	@Override
	public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
			throws IOException {
		String token = auth.token();
		request.getHeaders().setBearerAuth(token);
		ClientHttpResponse response = execution.execute(request, body);
		if (response.getStatusCode().value() != HttpStatus.UNAUTHORIZED.value()) {
			return response;
		}

		response.close();
		log.info("Jeton ScoDoc refusé (HTTP 401), renouvellement puis nouvel essai");
		String freshToken = auth.refresh(token);
		request.getHeaders().setBearerAuth(freshToken);
		return execution.execute(request, body);
	}

}
