package fr.evalio.backend.features.scodoc.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Crédits ECTS acquis / total (bloc {@code "ECTS"} du bulletin). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EctsDto(BigDecimal acquis, BigDecimal total) {
}
