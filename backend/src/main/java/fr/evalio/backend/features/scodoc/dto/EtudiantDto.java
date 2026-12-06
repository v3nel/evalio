package fr.evalio.backend.features.scodoc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Étudiant ScoDoc, réduit au strict nécessaire (RGPD) : ni date ou lieu de naissance, ni adresse,
 * ni téléphone, ni civilité.
 *
 * @param id      etudid ScoDoc
 * @param codeNip code NIP (identifiant université, utilisé pour relier le compte CAS)
 * @param email   email institutionnel ; présent dans le bulletin, absent des listes d'inscrits
 *                et de {@code /etudiants/nip/...} (où ScoDoc le range dans {@code adresses})
 * @param groups  groupes de l'étudiant dans le formsemestre ; présents seulement dans les listes
 *                d'inscrits ({@code /formsemestre/{id}/etudiants...}), absents ailleurs
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EtudiantDto(
		long id,
		@JsonProperty("code_nip") String codeNip,
		String email,
		String prenom,
		String nom,
		List<GroupeDto> groups) {

	/** Étudiant sans groupes (bulletin, recherche par NIP). */
	public EtudiantDto(long id, String codeNip, String email, String prenom, String nom) {
		this(id, codeNip, email, prenom, nom, null);
	}

}
