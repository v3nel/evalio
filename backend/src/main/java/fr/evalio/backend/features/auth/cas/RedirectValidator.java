package fr.evalio.backend.features.auth.cas;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;

/**
 * Valide le paramètre {@code redirect} de {@code GET /api/auth/cas/login}, c'est-à-dire la page du front où
 * renvoyer l'étudiant une fois connecté.
 *
 * <p>
 * Bloque la « redirection ouverte » : sans contrôle, {@code ?redirect=//site-pirate.fr} produirait un lien qui
 * commence par le domaine d'Evalio, passe par la vraie page de connexion de l'ENT, puis dépose l'étudiant sur un site
 * tiers (hameçonnage crédible). Seuls les chemins relatifs internes sont donc acceptés.
 */
public final class RedirectValidator {

	static final String DEFAULT_REDIRECT = "/";

	static final int MAX_LENGTH = 2048;

	private RedirectValidator() {
	}

	/**
	 * Accepte un chemin relatif interne : commence par "/", ne commence pas par "//", ne contient ni "\" ni "://", ni
	 * caractère de contrôle. Null ou vide → "/".
	 *
	 * @throws ApiException {@link ErrorCode#INVALID_REDIRECT} sinon
	 */
	public static String validate(String redirect) {
		if (redirect == null || redirect.isEmpty()) {
			return DEFAULT_REDIRECT;
		}
		if (redirect.length() > MAX_LENGTH
				|| !redirect.startsWith("/")
				|| redirect.startsWith("//")
				|| redirect.contains("\\")
				|| redirect.contains("://")
				// Les navigateurs retirent tabulations et retours à la ligne des URL : "/\t/evil.fr" devient "//evil.fr".
				|| redirect.chars().anyMatch(Character::isISOControl)) {
			throw new ApiException(ErrorCode.INVALID_REDIRECT);
		}
		return redirect;
	}

}
