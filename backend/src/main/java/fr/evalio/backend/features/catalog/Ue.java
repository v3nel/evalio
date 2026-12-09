package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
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

/** Unité d'enseignement d'un semestre. */
@Entity
@Table(name = "ue")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Ue {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "semester_id", nullable = false)
	private Semester semester;

	@Column(name = "scodoc_ue_id", nullable = false)
	private long scodocUeId;

	@Column(name = "code", nullable = false)
	private String code;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "ects", precision = 4, scale = 1)
	private BigDecimal ects;

	@Column(name = "position")
	private Integer position;

	public Ue(Semester semester, long scodocUeId, String code, String title, BigDecimal ects, Integer position) {
		this.semester = semester;
		this.scodocUeId = scodocUeId;
		this.code = code;
		this.title = title;
		this.ects = ects;
		this.position = position;
	}

}
