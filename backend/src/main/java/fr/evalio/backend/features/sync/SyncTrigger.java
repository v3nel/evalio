package fr.evalio.backend.features.sync;

/** Origine d'une synchronisation : le job planifié (issue 12) ou un admin (issue 26). */
public enum SyncTrigger {
	SCHEDULED, MANUAL
}
