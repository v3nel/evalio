package fr.evalio.backend.features.scodoc;

/**
 * ScoDoc n'a pas répondu à temps ({@code evalio.scodoc.connect-timeout} ou
 * {@code evalio.scodoc.read-timeout} dépassé). Sous-type de {@link ScoDocUnavailableException} :
 * distincte d'une 5xx pour le diagnostic, mais rejouée de la même façon.
 */
public class ScoDocTimeoutException extends ScoDocUnavailableException {

	public ScoDocTimeoutException(String message, Throwable cause) {
		super(message, cause);
	}

}
