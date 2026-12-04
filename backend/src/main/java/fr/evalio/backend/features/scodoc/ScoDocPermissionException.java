package fr.evalio.backend.features.scodoc;

/**
 * ScoDoc refuse l'accès : 403 (le compte de service n'a pas la permission), ou 401 persistant
 * (identifiants refusés, même après renouvellement du jeton). Jamais rejouée.
 */
public class ScoDocPermissionException extends ScoDocException {

	public ScoDocPermissionException(String message) {
		super(message);
	}

}
