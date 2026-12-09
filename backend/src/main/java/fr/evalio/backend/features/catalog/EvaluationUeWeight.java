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

/** Poids d'une évaluation vers une UE (BUT). */
@Entity
@Table(name = "evaluation_ue_weight")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EvaluationUeWeight {

	@EmbeddedId
	private EvaluationUeWeightId id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "evaluation_id", insertable = false, updatable = false)
	private Evaluation evaluation;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "ue_id", insertable = false, updatable = false)
	private Ue ue;

	@Column(name = "weight", nullable = false, precision = 6, scale = 2)
	private BigDecimal weight;

	public EvaluationUeWeight(EvaluationUeWeightId id, BigDecimal weight) {
		this.id = id;
		this.weight = weight;
	}

}
