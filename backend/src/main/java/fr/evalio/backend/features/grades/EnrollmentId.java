package fr.evalio.backend.features.grades;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record EnrollmentId(
		@Column(name = "student_id") UUID studentId,
		@Column(name = "semester_id") UUID semesterId) implements Serializable {
}
