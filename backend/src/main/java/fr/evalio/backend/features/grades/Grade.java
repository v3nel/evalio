package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.time.Instant;

import fr.evalio.backend.features.catalog.Evaluation;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Note d'un étudiant à une évaluation. Écrite par la synchronisation (upsert natif), lue par les services étudiants. */
@Entity
@Table(name = "grade")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Grade {

	@EmbeddedId
	private GradeId id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "evaluation_id", insertable = false, updatable = false)
	private Evaluation evaluation;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private GradeStatus status;

	/** Null sauf pour NOTE et ABS. */
	@Column(name = "score", precision = 5, scale = 2)
	private BigDecimal score;

	@Column(name = "max_score", nullable = false, precision = 5, scale = 2)
	private BigDecimal maxScore;

	@Column(name = "first_seen_at", nullable = false)
	private Instant firstSeenAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public Grade(GradeId id, GradeStatus status, BigDecimal score, BigDecimal maxScore, Instant firstSeenAt) {
		this.id = id;
		this.status = status;
		this.score = score;
		this.maxScore = maxScore;
		this.firstSeenAt = firstSeenAt;
		this.updatedAt = firstSeenAt;
	}

	@Override
	public String toString() {
		return "Grade[" + id + "]";
	}

}
