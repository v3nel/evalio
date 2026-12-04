package fr.evalio.backend.features.catalog;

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
@Table(name = "semester")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Semester {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "scodoc_formsemestre_id", nullable = false, unique = true)
	private long scodocFormsemestreId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "academic_year_id", nullable = false)
	private AcademicYear academicYear;

	@Column(name = "code", nullable = false)
	private String code;

	@Column(name = "label", nullable = false)
	private String label;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "dept_acronym", nullable = false)
	private String deptAcronym;

	public Semester(long scodocFormsemestreId, AcademicYear academicYear, String code, String label,
			LocalDate startDate, LocalDate endDate, String deptAcronym) {
		this.scodocFormsemestreId = scodocFormsemestreId;
		this.academicYear = academicYear;
		this.code = code;
		this.label = label;
		this.startDate = startDate;
		this.endDate = endDate;
		this.deptAcronym = deptAcronym;
	}

}
