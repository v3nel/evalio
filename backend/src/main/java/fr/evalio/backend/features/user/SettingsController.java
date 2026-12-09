package fr.evalio.backend.features.user;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.user.dto.SettingsPatch;
import fr.evalio.backend.features.user.dto.UserSettingsDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET} et {@code PATCH /api/me/settings} (page Paramètres). Les réglages sont ceux du <strong>compte</strong>
 * ({@link EvalioPrincipal#userId()}), pas de l'étudiant : la route est donc ouverte à tout utilisateur connecté, même
 * sans étudiant lié (voir {@code SecurityConfig#ME_SETTINGS_PATH}). Le {@code PATCH} est partiel et exige le jeton CSRF.
 */
@RestController
@RequestMapping("/api/me/settings")
@Tag(name = "Profil")
@ApiResponse(responseCode = "401", ref = "Unauthorized")
public class SettingsController {

	private final SettingsService settingsService;

	public SettingsController(SettingsService settingsService) {
		this.settingsService = settingsService;
	}

	@GetMapping
	@Operation(operationId = "getSettings", summary = "Réglages du compte",
			description = "Thème et notifications. Ouvert à tout utilisateur connecté, même sans étudiant lié.")
	@ApiResponse(responseCode = "200", description = "OK")
	public UserSettingsDto get(@AuthenticationPrincipal EvalioPrincipal me) {
		return settingsService.get(me.userId());
	}

	@PatchMapping
	@Operation(operationId = "updateSettings", summary = "Modifier les réglages (partiel)",
			description = "Seuls les champs présents (et non `null`) sont modifiés. Exige le jeton CSRF.")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	@ApiResponse(responseCode = "403", ref = "Forbidden")
	public UserSettingsDto patch(@AuthenticationPrincipal EvalioPrincipal me,
			@Valid @RequestBody SettingsPatch patch) {
		return settingsService.patch(me.userId(), patch);
	}

}
