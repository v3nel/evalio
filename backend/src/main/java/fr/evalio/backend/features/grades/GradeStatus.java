package fr.evalio.backend.features.grades;

/**
 * Statut d'une note : NOTE (valeur), ABS (absence injustifiée, compte 0), ABJ (absence justifiée, neutralisée),
 * DISP (dispense), ATT (en attente).
 */
public enum GradeStatus {
	NOTE, ABS, ABJ, DISP, ATT
}
