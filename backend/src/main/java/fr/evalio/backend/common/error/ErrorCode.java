package fr.evalio.backend.common.error;

import java.net.URI;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

	VALIDATION(
			HttpStatus.BAD_REQUEST,
			"validation",
			"Données invalides",
			"La requête contient des données invalides."),
	NOT_FOUND(
			HttpStatus.NOT_FOUND,
			"not-found",
			"Ressource introuvable",
			"La ressource demandée est introuvable."),
	CONFLICT(
			HttpStatus.CONFLICT,
			"conflict",
			"Conflit",
			"La requête entre en conflit avec l'état actuel de la ressource."),
	UNAUTHENTICATED(
			HttpStatus.UNAUTHORIZED,
			"unauthenticated",
			"Authentification requise",
			"Authentification requise."),
	FORBIDDEN(
			HttpStatus.FORBIDDEN,
			"forbidden",
			"Accès refusé",
			"Vous n'avez pas les droits nécessaires pour effectuer cette action."),
	STUDENT_NOT_FOUND(
			HttpStatus.NOT_FOUND,
			"student-not-found",
			"Étudiant introuvable",
			"Aucun étudiant correspondant n'a été trouvé."),
	CSRF(
			HttpStatus.FORBIDDEN,
			"csrf",
			"Jeton CSRF invalide",
			"Jeton de sécurité CSRF manquant ou invalide."),
	RATE_LIMITED(
			HttpStatus.TOO_MANY_REQUESTS,
			"rate-limited",
			"Trop de requêtes",
			"Trop de requêtes effectuées. Veuillez réessayer ultérieurement."),
	PAYLOAD_TOO_LARGE(
			HttpStatus.CONTENT_TOO_LARGE,
			"payload-too-large",
			"Corps de requête trop volumineux",
			"Le corps de la requête dépasse la taille maximale autorisée."),
	SYNC_RUNNING(
			HttpStatus.CONFLICT,
			"sync-running",
			"Synchronisation en cours",
			"Une synchronisation est déjà en cours."),
	INVALID_REDIRECT(
			HttpStatus.BAD_REQUEST,
			"invalid-redirect",
			"Redirection invalide",
			"L'adresse de redirection demandée n'est pas autorisée."),
	INTERNAL(
			HttpStatus.INTERNAL_SERVER_ERROR,
			"internal",
			"Erreur interne",
			"Erreur interne");

	private static final String TYPE_PREFIX = "urn:evalio:error:";

	private final HttpStatus status;
	private final URI typeUri;
	private final String title;
	private final String defaultMessage;

	ErrorCode(HttpStatus status, String slug, String title, String defaultMessage) {
		this.status = status;
		this.typeUri = URI.create(TYPE_PREFIX + slug);
		this.title = title;
		this.defaultMessage = defaultMessage;
	}

	public HttpStatus status() {
		return status;
	}

	public URI typeUri() {
		return typeUri;
	}

	public String title() {
		return title;
	}

	public String defaultMessage() {
		return defaultMessage;
	}

}
