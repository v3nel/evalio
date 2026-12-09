package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GradeRepository extends JpaRepository<Grade, GradeId> {

	/** Notes de l'étudiant dans un module, évaluation chargée en une requête (pas de N+1). */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			where g.id.studentId = :studentId
			  and ev.module.id = :moduleId
			order by ev.evalDate, ev.title
			""")
	List<Grade> findByStudentAndModule(@Param("studentId") UUID studentId, @Param("moduleId") UUID moduleId);

	/** Toutes les notes de l'étudiant pour un semestre, évaluation et module chargés. */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			join fetch ev.module m
			where g.id.studentId = :studentId
			  and m.semester.id = :semesterId
			""")
	List<Grade> findByStudentAndSemester(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId);

}
