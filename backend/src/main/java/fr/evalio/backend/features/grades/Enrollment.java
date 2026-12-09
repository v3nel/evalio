package fr.evalio.backend.features.grades;

import fr.evalio.backend.features.catalog.Semester;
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

/** Inscription d'un étudiant à un semestre : base de tous les filtres d'isolation étudiant. */
@Entity
@Table(name = "enrollment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Enrollment {

	@EmbeddedId
	private EnrollmentId id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "student_id", insertable = false, updatable = false)
	private Student student;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "semester_id", insertable = false, updatable = false)
	private Semester semester;

	@Column(name = "group_label", nullable = false)
	private String groupLabel;

	@Enumerated(EnumType.STRING)
	@Column(name = "state", nullable = false)
	private EnrollmentState state;

	public Enrollment(EnrollmentId id, String groupLabel, EnrollmentState state) {
		this.id = id;
		this.groupLabel = groupLabel;
		this.state = state;
	}

}
