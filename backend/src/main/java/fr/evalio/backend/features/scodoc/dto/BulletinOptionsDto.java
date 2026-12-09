package fr.evalio.backend.features.scodoc.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Options de publication du bulletin choisies par le département : ce qu'on a le droit
 * d'afficher à l'étudiant. Seules les options utiles à l'affichage des notes sont reprises.
 * <p>
 * Une option absente (version de ScoDoc plus ancienne) vaut {@code false} : dans le doute, on
 * n'affiche pas. Les paramètres sont des {@link Boolean} car Jackson 3 refuse par défaut de
 * mettre une valeur absente dans un {@code boolean}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BulletinOptionsDto(
		@JsonProperty("show_coef") Boolean showCoef,
		@JsonProperty("show_ects") Boolean showEcts,
		@JsonProperty("show_minmax") Boolean showMinmax,
		@JsonProperty("show_minmax_eval") Boolean showMinmaxEval,
		@JsonProperty("show_minmax_mod") Boolean showMinmaxMod,
		@JsonProperty("show_moypromo") Boolean showMoypromo,
		@JsonProperty("show_rangs") Boolean showRangs,
		@JsonProperty("show_ue_rangs") Boolean showUeRangs,
		@JsonProperty("show_mod_rangs") Boolean showModRangs,
		@JsonProperty("show_temporary") Boolean showTemporary,
		@JsonProperty("temporary_txt") String temporaryTxt,
		@JsonProperty("block_moyenne_generale") Boolean blockMoyenneGenerale) {

	public BulletinOptionsDto {
		showCoef = Boolean.TRUE.equals(showCoef);
		showEcts = Boolean.TRUE.equals(showEcts);
		showMinmax = Boolean.TRUE.equals(showMinmax);
		showMinmaxEval = Boolean.TRUE.equals(showMinmaxEval);
		showMinmaxMod = Boolean.TRUE.equals(showMinmaxMod);
		showMoypromo = Boolean.TRUE.equals(showMoypromo);
		showRangs = Boolean.TRUE.equals(showRangs);
		showUeRangs = Boolean.TRUE.equals(showUeRangs);
		showModRangs = Boolean.TRUE.equals(showModRangs);
		showTemporary = Boolean.TRUE.equals(showTemporary);
		blockMoyenneGenerale = Boolean.TRUE.equals(blockMoyenneGenerale);
	}

}
