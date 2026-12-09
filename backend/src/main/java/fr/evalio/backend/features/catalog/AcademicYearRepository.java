package fr.evalio.backend.features.catalog;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Référentiel : utilisé par la synchronisation et la rétention, jamais par un service étudiant. */
public interface AcademicYearRepository extends JpaRepository<AcademicYear, UUID> {

	Optional<AcademicYear> findByLabel(String label);

	/**
	 * Crée l'année si elle n'existe pas (issue 11). Une année existante n'est jamais modifiée : ses dates, et surtout
	 * sa date de purge, restent celles de sa création.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into academic_year (id, label, start_date, end_date, purge_on)
			values (gen_random_uuid(), :label, :startDate, :endDate, :purgeOn)
			on conflict (label) do nothing
			""", nativeQuery = true)
	int insertIfAbsent(@Param("label") String label, @Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate, @Param("purgeOn") LocalDate purgeOn);

	@Query("select y.id from AcademicYear y where y.label = :label")
	Optional<UUID> findIdByLabel(@Param("label") String label);
}
