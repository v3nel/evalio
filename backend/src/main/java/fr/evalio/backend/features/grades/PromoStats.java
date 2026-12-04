package fr.evalio.backend.features.grades;

import java.math.BigDecimal;

/** Projection : moyenne et effectif d'une promo (issue 21). */
public record PromoStats(BigDecimal average, long count) {

	/** JPQL {@code avg()} renvoie un Double : conversion à la construction. */
	public PromoStats(Double average, long count) {
		this(average == null ? null : BigDecimal.valueOf(average), count);
	}

}
