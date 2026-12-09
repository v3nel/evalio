package fr.evalio.backend.features.scodoc.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Bulletin BUT d'un étudiant dans un formsemestre
 * ({@code GET /etudiant/etudid/{etudid}/formsemestre/{formsemestre_id}/bulletin}).
 * <p>
 * Les maps sont indexées par acronyme d'UE ({@code "RT1.1"}) ou code de module ({@code "R101"}) ;
 * Jackson conserve l'ordre de ScoDoc.
 *
 * @param publie faux si le département n'a pas (encore) publié le bulletin : rien ne doit alors
 *               être montré à l'étudiant
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BulletinDto(
		boolean publie,
		EtudiantDto etudiant,
		SemestreBulletinDto semestre,
		Map<String, UeBulletinDto> ues,
		Map<String, ModuleBulletinDto> ressources,
		Map<String, ModuleBulletinDto> saes,
		BulletinOptionsDto options) {
}
