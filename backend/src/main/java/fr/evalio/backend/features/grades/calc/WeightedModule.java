package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Un module et son poids dans la moyenne générale, en entrée du rejeu de l'évolution.
 *
 * @param weight poids du module (coefficient choisi par l'appelant), positif ou nul
 * @param grades notes du module
 */
public record WeightedModule(BigDecimal weight, List<CalcGrade> grades) {

	public WeightedModule {
		Objects.requireNonNull(weight, "weight");
		if (weight.signum() < 0) {
			throw new IllegalArgumentException("Poids négatif : " + weight);
		}
		grades = List.copyOf(grades);
	}
}
