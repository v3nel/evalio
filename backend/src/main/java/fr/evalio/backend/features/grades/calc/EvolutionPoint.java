package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Point de la courbe d'évolution : moyenne générale telle qu'elle était à cette date. */
public record EvolutionPoint(LocalDate date, BigDecimal average) {
}
