package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfficialAverageRepository extends JpaRepository<OfficialAverage, UUID> {

	/**
	 * Toutes les moyennes officielles de l'étudiant, tous semestres et toutes portées, avec semestre, UE et module
	 * chargés en une requête (export RGPD). Filtrées par {@code student_id} uniquement.
	 */
	@Query("""
			select o from OfficialAverage o
			join fetch o.semester s
			left join fetch o.ue u
			left join fetch o.module m
			where o.student.id = :studentId
			order by s.startDate, s.id, o.scope, u.code nulls first, m.code nulls first
			""")
	List<OfficialAverage> findAllForStudent(@Param("studentId") UUID studentId);

	/** Moyennes officielles de l'étudiant pour un semestre. */
	@Query("""
			select o from OfficialAverage o
			where o.student.id = :studentId and o.semester.id = :semesterId
			""")
	List<OfficialAverage> findByStudentAndSemester(@Param("studentId") UUID studentId,
			@Param("semesterId") UUID semesterId);

	/**
	 * Moyennes officielles de module ({@code scope = MODULE}) de l'étudiant pour un semestre, avec les statistiques de
	 * promo que ScoDoc a publiées avec elles : une seule requête pour toute la liste des modules.
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.ModuleOfficialAverage(o.module.id, o.value, o.promoAvg, o.promoCount)
			from OfficialAverage o
			where o.student.id = :studentId and o.semester.id = :semesterId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.MODULE
			""")
	List<ModuleOfficialAverage> findModuleAverages(@Param("studentId") UUID studentId,
			@Param("semesterId") UUID semesterId);

	/** Moyenne officielle de module de l'étudiant (vide si ScoDoc n'en publie pas), avec les statistiques de promo. */
	@Query("""
			select new fr.evalio.backend.features.grades.ModuleOfficialAverage(o.module.id, o.value, o.promoAvg, o.promoCount)
			from OfficialAverage o
			where o.student.id = :studentId and o.module.id = :moduleId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.MODULE
			""")
	Optional<ModuleOfficialAverage> findModuleAverage(@Param("studentId") UUID studentId,
			@Param("moduleId") UUID moduleId);

	/** Moyennes officielles d'UE ({@code scope = UE}) de l'étudiant pour un semestre : une requête pour toute la liste. */
	@Query("""
			select new fr.evalio.backend.features.grades.UeOfficialAverage(o.ue.id, o.value)
			from OfficialAverage o
			where o.student.id = :studentId and o.semester.id = :semesterId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.UE
			""")
	List<UeOfficialAverage> findUeAverages(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId);

	/**
	 * Moyenne officielle du semestre ({@code scope = SEMESTER}, {@code ueId} null) <strong>et</strong> moyennes
	 * officielles d'UE ({@code scope = UE}) de l'étudiant, en une seule requête (tableau de bord, issue 23).
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.UeOfficialAverage(o.ue.id, o.value)
			from OfficialAverage o
			where o.student.id = :studentId and o.semester.id = :semesterId
			  and o.scope in (fr.evalio.backend.features.grades.AverageScope.SEMESTER,
			                  fr.evalio.backend.features.grades.AverageScope.UE)
			""")
	List<UeOfficialAverage> findSemesterAndUeAverages(@Param("studentId") UUID studentId,
			@Param("semesterId") UUID semesterId);

	/** Moyenne officielle d'une UE de l'étudiant (vide si ScoDoc n'en publie pas). */
	@Query("""
			select new fr.evalio.backend.features.grades.UeOfficialAverage(o.ue.id, o.value)
			from OfficialAverage o
			where o.student.id = :studentId and o.ue.id = :ueId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.UE
			""")
	Optional<UeOfficialAverage> findUeAverage(@Param("studentId") UUID studentId, @Param("ueId") UUID ueId);

	/**
	 * Moyennes officielles « module dans l'UE » ({@code scope = MODULE_IN_UE}) de l'étudiant pour une UE : une requête
	 * pour tous les modules de l'UE. C'est la moyenne que ScoDoc utilise réellement pour calculer la moyenne de l'UE.
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.ModuleInUeAverage(o.module.id, o.value)
			from OfficialAverage o
			where o.student.id = :studentId and o.ue.id = :ueId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.MODULE_IN_UE
			""")
	List<ModuleInUeAverage> findModuleInUeAverages(@Param("studentId") UUID studentId, @Param("ueId") UUID ueId);

	/**
	 * Moyenne et effectif de la promo pour un module (issue 21). Agrégat seulement : aucune note individuelle ne sort.
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.PromoStats(avg(o.value), count(o))
			from OfficialAverage o
			where o.semester.id = :semesterId
			  and o.scope = fr.evalio.backend.features.grades.AverageScope.MODULE
			  and o.module.id = :moduleId
			""")
	PromoStats promoStatsForModule(@Param("semesterId") UUID semesterId, @Param("moduleId") UUID moduleId);

	/**
	 * Upsert idempotent (issue 11) sur la contrainte {@code uq_official_average} ({@code nulls not distinct}) :
	 * réécrit la ligne seulement si une valeur a changé.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into official_average (id, student_id, semester_id, scope, ue_id, module_id, value, promo_avg,
			                              promo_count, rank)
			values (gen_random_uuid(), :studentId, :semesterId, :scope, cast(:ueId as uuid), cast(:moduleId as uuid),
			        :value, cast(:promoAvg as numeric), cast(:promoCount as int), cast(:rank as int))
			on conflict on constraint uq_official_average do update
			  set value = excluded.value, promo_avg = excluded.promo_avg, promo_count = excluded.promo_count,
			      rank = excluded.rank
			  where (official_average.value, official_average.promo_avg, official_average.promo_count,
			         official_average.rank)
			        is distinct from (excluded.value, excluded.promo_avg, excluded.promo_count, excluded.rank)
			""", nativeQuery = true)
	int upsert(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId,
			@Param("scope") String scope, @Param("ueId") UUID ueId, @Param("moduleId") UUID moduleId,
			@Param("value") BigDecimal value, @Param("promoAvg") BigDecimal promoAvg,
			@Param("promoCount") Integer promoCount, @Param("rank") Integer rank);

	/** Clés des moyennes de l'étudiant pour un semestre (synchronisation : suppression des moyennes disparues). */
	@Query(value = """
			select id as id, scope as scope, ue_id as ueId, module_id as moduleId
			from official_average
			where student_id = :studentId and semester_id = :semesterId
			""", nativeQuery = true)
	List<AverageKey> findKeysByStudentAndSemester(@Param("studentId") UUID studentId,
			@Param("semesterId") UUID semesterId);

	/** Projection de {@link #findKeysByStudentAndSemester}. */
	interface AverageKey {

		UUID getId();

		String getScope();

		UUID getUeId();

		UUID getModuleId();

	}

}
