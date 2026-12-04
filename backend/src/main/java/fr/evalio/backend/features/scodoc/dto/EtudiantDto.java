package fr.evalio.backend.features.scodoc.dto;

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
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EtudiantDto(
		long id,
		@JsonProperty("code_nip") String codeNip,
		String email,
		String prenom,
		String nom) {
}
