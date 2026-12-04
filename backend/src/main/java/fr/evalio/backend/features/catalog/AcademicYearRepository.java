package fr.evalio.backend.features.catalog;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Référentiel : utilisé par la synchronisation et la rétention, jamais par un service étudiant. */
public interface AcademicYearRepository extends JpaRepository<AcademicYear, UUID> {

	Optional<AcademicYear> findByLabel(String label);

}
