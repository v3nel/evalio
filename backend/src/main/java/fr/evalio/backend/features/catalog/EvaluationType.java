package fr.evalio.backend.features.catalog;

import java.util.Arrays;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Type d'évaluation, stocké avec les libellés de la contrainte SQL ('Projet', 'Soutenance'…). */
public enum EvaluationType {

	TP("TP"), DS("DS"), PROJET("Projet"), SOUTENANCE("Soutenance"), AUTRE("AUTRE");

	private final String dbValue;

	EvaluationType(String dbValue) {
		this.dbValue = dbValue;
	}

	public String dbValue() {
		return dbValue;
	}

	public static EvaluationType fromDbValue(String value) {
		return Arrays.stream(values())
			.filter(t -> t.dbValue.equals(value))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Type d'évaluation inconnu : " + value));
	}

	@Converter(autoApply = true)
	public static class JpaConverter implements AttributeConverter<EvaluationType, String> {

		@Override
		public String convertToDatabaseColumn(EvaluationType type) {
			return type == null ? null : type.dbValue;
		}

		@Override
		public EvaluationType convertToEntityAttribute(String value) {
			return value == null ? null : fromDbValue(value);
		}

	}

}
