package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Réponse de {@code POST /ScoDoc/api/tokens}.
 * <p>
 * {@link #toString()} masque le jeton pour qu'il ne puisse jamais finir dans un log.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TokenDto(String token) {

	@Override
	public String toString() {
		return "TokenDto[token=******]";
	}

}
