package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.UUID;

import fr.evalio.backend.features.catalog.Module;
import fr.evalio.backend.features.catalog.Semester;
import fr.evalio.backend.features.catalog.Ue;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/** Moyenne officielle ScoDoc (semestre, UE, module, module dans une UE) avec statistiques de promo. */
@Entity
@Table(name = "official_average")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OfficialAverage {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "student_id", nullable = false)
	private Student student;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "semester_id", nullable = false)
	private Semester semester;

	@Enumerated(EnumType.STRING)
	@Column(name = "scope", nullable = false)
	private AverageScope scope;

	/** Renseigné pour UE et MODULE_IN_UE. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "ue_id")
	private Ue ue;

	/** Renseigné pour MODULE et MODULE_IN_UE. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "module_id")
	private Module module;

	@Column(name = "value", nullable = false, precision = 5, scale = 2)
	private BigDecimal value;

	/** Absente si ScoDoc ne publie pas la moyenne de promo (option {@code show_moypromo}, V5). */
	@Column(name = "promo_avg", precision = 5, scale = 2)
	private BigDecimal promoAvg;

	/** Absent si ScoDoc ne publie pas l'effectif de la promo (option {@code show_moypromo}, V5). */
	@Column(name = "promo_count")
	private Integer promoCount;

	@Column(name = "rank")
	private Integer rank;

	public OfficialAverage(Student student, Semester semester, AverageScope scope, Ue ue, Module module,
			BigDecimal value, BigDecimal promoAvg, Integer promoCount, Integer rank) {
		this.student = student;
		this.semester = semester;
		this.scope = scope;
		this.ue = ue;
		this.module = module;
		this.value = value;
		this.promoAvg = promoAvg;
		this.promoCount = promoCount;
		this.rank = rank;
	}

}
