package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Note (ou moyenne) telle que renvoyée par ScoDoc, avec les statistiques de la promotion.
 * <p>
 * Les valeurs restent des chaînes : ScoDoc renvoie {@code "14.50"}, {@code "08.99"} (zéro initial),
 * mais aussi {@code "~"} (pas de note), {@code "ABS"}, {@code "EXC"}, {@code "ATT"}... qu'un
 * {@code double} ne sait pas représenter. Les valeurs numériques sont à convertir en
 * {@link java.math.BigDecimal}, jamais en {@code double}.
 *
 * @param moy   moyenne de la promotion (à n'afficher que si l'option {@code show_moypromo} est active)
 * @param rang  rang de l'étudiant (moyennes d'UE et de module seulement), par exemple {@code "10"} ou
 *              {@code "3 ex"} en cas d'ex æquo
 * @param total effectif classé (moyennes d'UE et de module seulement)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NoteDto(String value, String min, String max, String moy, String rang, Integer total) {

	/** Note d'évaluation : ni rang ni effectif. */
	public NoteDto(String value, String min, String max, String moy) {
		this(value, min, max, moy, null, null);
	}

}
