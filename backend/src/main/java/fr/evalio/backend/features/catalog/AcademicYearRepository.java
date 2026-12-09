package fr.evalio.backend.features.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

	/**
	 * Année verrouillée en écriture ({@code select ... for update}) pour la durée de la transaction : la purge (issue
	 * 27) s'en sert pour qu'aucune autre transaction n'y rattache de ligne ni ne la purge en même temps.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select y from AcademicYear y where y.label = :label")
	Optional<AcademicYear> findByLabelForUpdate(@Param("label") String label);

	/** Libellés des années dont la date de purge est atteinte ({@code purge_on <= today}), la plus ancienne d'abord. */
	@Query("select y.label from AcademicYear y where y.purgeOn <= :today order by y.purgeOn, y.label")
	List<String> findLabelsDue(@Param("today") LocalDate today);

	/** Vrai si cette année existe et que sa date de purge est atteinte : plus rien ne doit y être synchronisé. */
	boolean existsByLabelAndPurgeOnLessThanEqual(String label, LocalDate today);
}
