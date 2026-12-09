package fr.evalio.backend.features.scodoc;

/**
 * Erreur lors d'un appel à ScoDoc. Classe mère des erreurs du client ScoDoc, utilisée telle quelle
 * pour les réponses inattendues (autre code 4xx, JSON illisible).
 * <p>
 * Les messages ne contiennent jamais de donnée personnelle (NIP, etudid, nom...), ni l'URL
 * appelée, ni le corps de la réponse : seulement le code HTTP ou la nature de la panne.
 */
public class ScoDocException extends RuntimeException {

	public ScoDocException(String message) {
		super(message);
	}

	public ScoDocException(String message, Throwable cause) {
		super(message, cause);
	}

}
