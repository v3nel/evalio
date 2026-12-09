package fr.evalio.backend.featureflags;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Réglages des feature flags ({@code evalio.feature-flags}).
 *
 * @param defaults valeurs locales des flags quand ConfigCat n'est pas joignable ou pas configuré
 * @param userSalt clé secrète du HMAC qui pseudonymise l'identifiant utilisateur envoyé à ConfigCat
 * ({@link ConfigCatUsers}) ; variable {@code EVALIO_FEATURE_FLAGS_USER_SALT}, obligatoire en prod
 */
@ConfigurationProperties(prefix = "evalio.feature-flags")
@Validated
public record FeatureFlagProperties(Map<String, Boolean> defaults, @NotBlank String userSalt) {

	public FeatureFlagProperties {
		defaults = defaults == null ? Map.of() : Map.copyOf(defaults);
	}

	/** Le sel est un secret : jamais dans un log ni un message d'erreur. */
	@Override
	public String toString() {
		return "FeatureFlagProperties[defaults=" + defaults + ", userSalt=******]";
	}

}
