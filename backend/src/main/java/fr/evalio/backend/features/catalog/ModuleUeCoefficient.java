package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Coefficient d'un module dans une UE (BUT). */
@Entity
@Table(name = "module_ue_coefficient")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ModuleUeCoefficient {

	@EmbeddedId
	private ModuleUeCoefficientId id;

	// les colonnes sont écrites via l'id composite : associations en lecture seule
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "module_id", insertable = false, updatable = false)
	private Module module;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "ue_id", insertable = false, updatable = false)
	private Ue ue;

	@Column(name = "coefficient", nullable = false, precision = 6, scale = 2)
	private BigDecimal coefficient;

	public ModuleUeCoefficient(ModuleUeCoefficientId id, BigDecimal coefficient) {
		this.id = id;
		this.coefficient = coefficient;
	}

}
