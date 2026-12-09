package fr.evalio.backend.features.scodoc;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

/**
 * Traduction des erreurs HTTP et réseau en exceptions ScoDoc.
 * <p>
 * Ni l'URL (elle peut contenir un NIP), ni le corps de la réponse ne sont repris dans les messages.
 * Les exceptions Spring d'origine ne sont pas chaînées pour la même raison : leur message contient
 * l'URL complète.
 */
final class ScoDocErrors {

	private ScoDocErrors() {
	}

	/** Gestionnaire de statut pour {@code RestClient.Builder#defaultStatusHandler}. */
	static void throwForStatus(HttpRequest request, ClientHttpResponse response) throws IOException {
		throw forStatus(response.getStatusCode());
	}

	static ScoDocException forStatus(HttpStatusCode status) {
		int code = status.value();
		if (code == HttpStatus.UNAUTHORIZED.value()) {
			return new ScoDocPermissionException("ScoDoc a refusé l'authentification (HTTP 401)");
		}
		if (code == HttpStatus.FORBIDDEN.value()) {
			return new ScoDocPermissionException("ScoDoc a refusé l'accès (HTTP 403)");
		}
		if (code == HttpStatus.NOT_FOUND.value()) {
			return new ScoDocNotFoundException("ScoDoc : ressource introuvable ou paramètre invalide (HTTP 404)");
		}
		if (status.is5xxServerError() || code == HttpStatus.TOO_MANY_REQUESTS.value()) {
			return new ScoDocUnavailableException("ScoDoc est indisponible (HTTP " + code + ")");
		}
		return new ScoDocException("Réponse inattendue de ScoDoc (HTTP " + code + ")");
	}

	/** Traduit une exception du {@code RestClient} qui n'est pas déjà une {@link ScoDocException}. */
	static ScoDocException translate(RestClientException ex) {
		if (ex instanceof ResourceAccessException access) {
			// La cause racine (HttpTimeoutException, ConnectException...) ne contient pas l'URL,
			// contrairement au message de la ResourceAccessException elle-même.
			Throwable root = access.getMostSpecificCause();
			Throwable cause = (root == access) ? null : root;
			if (root instanceof HttpTimeoutException || root instanceof SocketTimeoutException) {
				return new ScoDocTimeoutException("ScoDoc n'a pas répondu à temps", cause);
			}
			return new ScoDocUnavailableException("ScoDoc est injoignable", cause);
		}
		return new ScoDocException("Réponse de ScoDoc illisible (" + ex.getClass().getSimpleName() + ")");
	}

}
