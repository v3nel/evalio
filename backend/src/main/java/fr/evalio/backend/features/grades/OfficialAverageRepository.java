package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfficialAverageRepository extends JpaRepository<OfficialAverage, UUID> {

	/** Moyennes officielles de l'étudiant pour un semestre. */
	@Query("""
			select o from OfficialAverage o
			where o.student.id = :studentId and o.semester.id = :semesterId
			""")
	List<OfficialAverage> findByStudentAndSemester(@Param("studentId") UUID studentId,
			@Param("semesterId") UUID semesterId);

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

}
