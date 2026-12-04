package fr.evalio.backend.features.user;

import java.util.Arrays;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Thème d'affichage, stocké en minuscules ('light', 'dark', 'system') comme dans la contrainte SQL. */
public enum Theme {

	LIGHT, DARK, SYSTEM;

	public String dbValue() {
		return name().toLowerCase();
	}

	public static Theme fromDbValue(String value) {
		return Arrays.stream(values())
			.filter(t -> t.dbValue().equals(value))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Thème inconnu : " + value));
	}

	@Converter(autoApply = true)
	public static class JpaConverter implements AttributeConverter<Theme, String> {

		@Override
		public String convertToDatabaseColumn(Theme theme) {
			return theme == null ? null : theme.dbValue();
		}

		@Override
		public Theme convertToEntityAttribute(String value) {
			return value == null ? null : fromDbValue(value);
		}

	}

}
