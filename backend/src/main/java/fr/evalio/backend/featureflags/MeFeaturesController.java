package fr.evalio.backend.featureflags;

import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me/features} : flags d'interface ({@code FeatureFlagMap} de {@code types.ts}), objet
 * {@code { [clé]: boolean }}. Ouvert à tout utilisateur connecté, même sans étudiant lié (voir {@code SecurityConfig}).
 * L'utilisateur transmis à ConfigCat est pseudonymisé ({@link ConfigCatUsers}) : aucune donnée personnelle ne sort.
 */
@RestController
@RequestMapping("/api/me")
@Tag(name = "Fonctionnalités")
public class MeFeaturesController {

	private final FeatureFlags featureFlags;

	public MeFeaturesController(FeatureFlags featureFlags) {
		this.featureFlags = featureFlags;
	}

	@GetMapping("/features")
	@Operation(operationId = "getFeatures", summary = "Flags d'interface",
			description = "Objet `{ clé: booléen }`. Ouvert à tout utilisateur connecté, même sans étudiant lié.")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "401", ref = "Unauthorized")
	public Map<String, Boolean> features() {
		return featureFlags.uiFlags();
	}

}
