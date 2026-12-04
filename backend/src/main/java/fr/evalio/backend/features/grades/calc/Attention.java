package fr.evalio.backend.features.grades.calc;

import java.math.BigDecimal;

/**
 * UE non validée la plus proche du seuil : {@code pointsMissing = 10 - moyenne}.
 */
public record Attention(String ueId, String ueCode, BigDecimal pointsMissing) {
}
