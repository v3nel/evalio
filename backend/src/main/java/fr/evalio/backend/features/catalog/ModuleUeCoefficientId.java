package fr.evalio.backend.features.catalog;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record ModuleUeCoefficientId(
		@Column(name = "module_id") UUID moduleId,
		@Column(name = "ue_id") UUID ueId) implements Serializable {
}
