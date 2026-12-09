package fr.evalio.backend.featureflags;

import java.util.Map;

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
public class MeFeaturesController {

	private final FeatureFlags featureFlags;

	public MeFeaturesController(FeatureFlags featureFlags) {
		this.featureFlags = featureFlags;
	}

	@GetMapping("/features")
	public Map<String, Boolean> features() {
		return featureFlags.uiFlags();
	}

}
