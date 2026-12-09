package fr.evalio.backend.features.user.dto;

import fr.evalio.backend.features.user.Theme;
import fr.evalio.backend.features.user.UserSettings;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Réglages du compte, exactement {@code UserSettings} de {@code types.ts} :
 * {@code {"theme":"light|dark|system","notifyOnNewGrade":boolean}}.
 */
@Schema(name = "UserSettings")
public record UserSettingsDto(Theme theme, boolean notifyOnNewGrade) {

	public static UserSettingsDto from(UserSettings settings) {
		return new UserSettingsDto(settings.getTheme(), settings.isNotifyOnNewGrade());
	}

}
