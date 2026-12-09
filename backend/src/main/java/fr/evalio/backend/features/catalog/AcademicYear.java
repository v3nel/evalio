package fr.evalio.backend.features.catalog;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Année universitaire : racine de la purge RGPD (cascade SQL vers toutes ses données). */
@Entity
@Table(name = "academic_year")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AcademicYear {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "label", nullable = false, unique = true)
	private String label;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "purge_on", nullable = false)
	private LocalDate purgeOn;

	public AcademicYear(String label, LocalDate startDate, LocalDate endDate, LocalDate purgeOn) {
		this.label = label;
		this.startDate = startDate;
		this.endDate = endDate;
		this.purgeOn = purgeOn;
	}

}
