package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * Une unité d'enseignement (UE) d'un semestre.
 *
 * @param externalId id côté source (ue_id pour ScoDoc)
 * @param code       code de l'UE, par exemple « UE1.1 » ; sert de clé dans les coefficients et les poids
 * @param ects       crédits ECTS, absents si la source ne les donne pas
 * @param position   ordre d'affichage
 */
public record SourceUe(
		long externalId,
		String code,
		String title,
		@Nullable BigDecimal ects,
		int position) {

	public SourceUe {
		Objects.requireNonNull(code, "code");
		Objects.requireNonNull(title, "title");
	}

}
