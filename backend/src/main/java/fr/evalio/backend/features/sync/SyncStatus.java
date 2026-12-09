package fr.evalio.backend.features.sync;

/**
 * État d'un run de synchronisation.
 * <ul>
 * <li>{@code RUNNING} : en cours (au plus un à la fois, index unique partiel en base) ;</li>
 * <li>{@code SUCCESS} : aucune erreur ;</li>
 * <li>{@code PARTIAL} : des erreurs, mais au moins un bulletin écrit ;</li>
 * <li>{@code FAILED} : arrêt (droits ScoDoc, erreur inattendue, run interrompu) ou aucun bulletin écrit.</li>
 * </ul>
 */
public enum SyncStatus {
	RUNNING, SUCCESS, PARTIAL, FAILED
}
