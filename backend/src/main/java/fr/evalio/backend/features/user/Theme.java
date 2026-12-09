package fr.evalio.backend.features.user;

import java.util.Arrays;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Thème d'affichage. Stocké en minuscules ('light', 'dark', 'system') comme dans la contrainte SQL, et écrit/lu en JSON
 * sous la même forme ({@code "theme":"dark"}, {@code UserSettings.theme} de {@code types.ts}) grâce à
 * {@link #dbValue()} annoté {@link JsonValue} : Jackson utilise alors cette valeur pour la sérialisation comme pour la
 * désérialisation (sensible à la casse : {@code "Dark"} est refusé).
 */
public enum Theme {

	LIGHT, DARK, SYSTEM;

	@JsonValue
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
