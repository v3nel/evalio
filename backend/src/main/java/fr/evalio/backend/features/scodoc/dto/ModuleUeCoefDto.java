package fr.evalio.backend.features.scodoc.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Coefficient d'un module dans une UE (programme). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ModuleUeCoefDto(@JsonProperty("ue_id") long ueId, BigDecimal coef) {
}
