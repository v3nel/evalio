package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "evaluation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Evaluation {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "scodoc_evaluation_id", nullable = false, unique = true)
	private long scodocEvaluationId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "module_id", nullable = false)
	private Module module;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "type", nullable = false)
	private EvaluationType type;

	/** Type brut ScoDoc (0 normale, 1 rattrapage, 2 session 2, 3 bonus…). */
	@Column(name = "scodoc_type", nullable = false)
	private int scodocType;

	@Column(name = "eval_date")
	private LocalDate evalDate;

	@Column(name = "coefficient", nullable = false, precision = 6, scale = 2)
	private BigDecimal coefficient;

	public Evaluation(long scodocEvaluationId, Module module, String title, EvaluationType type, int scodocType,
			LocalDate evalDate, BigDecimal coefficient) {
		this.scodocEvaluationId = scodocEvaluationId;
		this.module = module;
		this.title = title;
		this.type = type;
		this.scodocType = scodocType;
		this.evalDate = evalDate;
		this.coefficient = coefficient;
	}

}
