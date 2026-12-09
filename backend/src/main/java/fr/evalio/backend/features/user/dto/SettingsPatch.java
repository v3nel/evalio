package fr.evalio.backend.features.user.dto;

import fr.evalio.backend.features.user.Theme;
import org.jspecify.annotations.Nullable;

/**
 * Corps du {@code PATCH /api/me/settings} : un champ absent (ou {@code null}) n'est pas modifié.
 *
 * <p>
 * {@code Boolean} et non {@code boolean} : un primitif vaut {@code false} quand le champ est absent, ce qui
 * désactiverait silencieusement les notifications à chaque {@code PATCH {"theme":"dark"}}. Il n'existe donc aucun
 * moyen d'envoyer « absent » avec un primitif ; l'objet permet de distinguer {@code null} (absent) de {@code false}.
 *
 * <p>
 * Un thème inconnu ({@code "pink"}), un type erroné ({@code "notifyOnNewGrade":"oui"}) ou un champ inconnu
 * ({@code "color"}) donnent un 400 {@code VALIDATION} avec le nom du champ fautif
 * ({@code ApiExceptionHandler#handleHttpMessageNotReadable}).
 */
public record SettingsPatch(@Nullable Theme theme, @Nullable Boolean notifyOnNewGrade) {
}
