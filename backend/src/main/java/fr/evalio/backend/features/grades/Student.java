package fr.evalio.backend.features.grades;

import java.time.Instant;
import java.util.UUID;

import fr.evalio.backend.features.catalog.AcademicYear;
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

/** Étudiant synchronisé depuis ScoDoc : identité minimale, rien d'autre du bulletin (RGPD). */
@Entity
@Table(name = "student")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Student {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "scodoc_etudid", nullable = false, unique = true)
	private long scodocEtudid;

	@Column(name = "nip", nullable = false)
	private String nip;

	@Column(name = "email", nullable = false)
	private String email;

	@Column(name = "first_name", nullable = false)
	private String firstName;

	@Column(name = "last_name", nullable = false)
	private String lastName;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "academic_year_id", nullable = false)
	private AcademicYear academicYear;

	@Column(name = "last_synced_at", nullable = false)
	private Instant lastSyncedAt;

	public Student(long scodocEtudid, String nip, String email, String firstName, String lastName,
			AcademicYear academicYear, Instant lastSyncedAt) {
		this.scodocEtudid = scodocEtudid;
		this.nip = nip;
		this.email = email;
		this.firstName = firstName;
		this.lastName = lastName;
		this.academicYear = academicYear;
		this.lastSyncedAt = lastSyncedAt;
	}

	/** Jamais de donnée personnelle dans les logs : seul l'id technique sort. */
	@Override
	public String toString() {
		return "Student[" + id + "]";
	}

}
