package fr.evalio.backend.features.scodoc;

/**
 * ScoDoc répond 404. Attention : ScoDoc renvoie aussi 404 pour un paramètre manquant ou invalide,
 * ce n'est donc pas forcément un « objet inexistant ». Jamais rejouée.
 */
public class ScoDocNotFoundException extends ScoDocException {

	public ScoDocNotFoundException(String message) {
		super(message);
	}

}
