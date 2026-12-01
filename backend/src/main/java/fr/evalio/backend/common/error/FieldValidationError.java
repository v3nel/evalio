package fr.evalio.backend.common.error;

public record FieldValidationError(String field, String message) {
}
