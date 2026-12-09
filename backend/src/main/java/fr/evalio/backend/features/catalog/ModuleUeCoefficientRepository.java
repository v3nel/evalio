package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Coefficients des modules dans les UE : écrits par la synchronisation (issue 11). */
public interface ModuleUeCoefficientRepository extends JpaRepository<ModuleUeCoefficient, ModuleUeCoefficientId> {

	/**
	 * Contributions de tous les modules d'un semestre, UE chargée (une requête pour toute la liste), dans l'ordre des
	 * UE. Aucune donnée d'étudiant : le semestre doit avoir été vérifié ({@code SemesterQueryService#requireEnrolled}).
	 */
	@Query("""
			select c from ModuleUeCoefficient c
			join fetch c.ue u
			join c.module m
			where m.semester.id = :semesterId
			order by u.position, u.code
			""")
	List<ModuleUeCoefficient> findBySemesterWithUe(@Param("semesterId") UUID semesterId);

	/** Contributions d'un module, UE chargée, dans l'ordre des UE. */
	@Query("""
			select c from ModuleUeCoefficient c
			join fetch c.ue u
			where c.id.moduleId = :moduleId
			order by u.position, u.code
			""")
	List<ModuleUeCoefficient> findByModuleWithUe(@Param("moduleId") UUID moduleId);

	/**
	 * Modules d'une UE avec leur coefficient dans cette UE, module chargé (une requête), dans l'ordre du programme.
	 * Aucune donnée d'étudiant : l'UE doit avoir été vérifiée ({@code UeRepository#findUeForStudent}).
	 */
	@Query("""
			select c from ModuleUeCoefficient c
			join fetch c.module m
			where c.id.ueId = :ueId
			order by m.position, m.code
			""")
	List<ModuleUeCoefficient> findByUeWithModule(@Param("ueId") UUID ueId);

	/** Upsert idempotent : réécrit la ligne seulement si le coefficient a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into module_ue_coefficient (module_id, ue_id, coefficient)
			values (:moduleId, :ueId, :coefficient)
			on conflict (module_id, ue_id) do update
			  set coefficient = excluded.coefficient
			  where module_ue_coefficient.coefficient is distinct from excluded.coefficient
			""", nativeQuery = true)
	int upsert(@Param("moduleId") UUID moduleId, @Param("ueId") UUID ueId,
			@Param("coefficient") BigDecimal coefficient);

	/** Supprime les coefficients du module vers les UE qui ne sont plus dans le programme. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = "delete from module_ue_coefficient where module_id = :moduleId and ue_id not in (:keptUeIds)",
			nativeQuery = true)
	int deleteOthers(@Param("moduleId") UUID moduleId, @Param("keptUeIds") Collection<UUID> keptUeIds);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = "delete from module_ue_coefficient where module_id = :moduleId", nativeQuery = true)
	int deleteAllOfModule(@Param("moduleId") UUID moduleId);

}
