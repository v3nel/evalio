package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Note (ou moyenne) telle que renvoyée par ScoDoc, avec les statistiques de la promotion.
 * <p>
 * Les valeurs restent des chaînes : ScoDoc renvoie {@code "14.50"}, {@code "08.99"} (zéro initial),
 * mais aussi {@code "~"} (pas de note), {@code "ABS"}, {@code "EXC"}, {@code "ATT"}... qu'un
 * {@code double} ne sait pas représenter. Les valeurs numériques sont à convertir en
 * {@link java.math.BigDecimal}, jamais en {@code double}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NoteDto(String value, String min, String max, String moy) {
}
