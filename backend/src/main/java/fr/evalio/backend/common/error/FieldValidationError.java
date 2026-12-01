package fr.evalio.backend.common.error;

/**
 * Détail d'une erreur de validation sur un champ ou paramètre d'entrée,
 * exposé dans la propriété {@code errors} d'un {@code ProblemDetail} 400.
 */
public record FieldValidationError(String field, String message) {
}
