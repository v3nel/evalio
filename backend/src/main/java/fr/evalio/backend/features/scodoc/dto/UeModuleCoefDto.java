package fr.evalio.backend.features.scodoc.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Contribution d'une ressource ou d'une SAÉ à une UE, dans le bulletin
 * ({@code ues.<UE>.ressources.<code>} et {@code ues.<UE>.saes.<code>}).
 *
 * @param id      id du moduleimpl
 * @param coef    coefficient du module dans l'UE
 * @param moyenne moyenne de l'étudiant dans ce module pour cette UE (chaîne, voir {@link NoteDto})
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UeModuleCoefDto(long id, BigDecimal coef, String moyenne) {
}
