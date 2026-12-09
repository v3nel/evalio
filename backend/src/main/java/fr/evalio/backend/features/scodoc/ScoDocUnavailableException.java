package fr.evalio.backend.features.scodoc;

/**
 * ScoDoc est indisponible : erreur 5xx, 429, ou erreur réseau. Erreur transitoire, rejouée par
 * {@link ScoDocClient} avec backoff.
 */
public class ScoDocUnavailableException extends ScoDocException {

	public ScoDocUnavailableException(String message) {
		super(message);
	}

	public ScoDocUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}

}
