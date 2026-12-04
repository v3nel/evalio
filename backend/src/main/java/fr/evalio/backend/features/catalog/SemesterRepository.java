package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SemesterRepository extends JpaRepository<Semester, UUID> {

	/** Semestres auxquels l'étudiant est inscrit, du plus ancien au plus récent. */
	@Query("""
			select s from Semester s
			where exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId and e.id.semesterId = s.id)
			order by s.startDate
			""")
	List<Semester> findForStudent(@Param("studentId") UUID studentId);

	/** Le semestre, seulement si l'étudiant y est inscrit. */
	@Query("""
			select s from Semester s
			where s.id = :semesterId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId and e.id.semesterId = s.id)
			""")
	Optional<Semester> findSemesterForStudent(@Param("semesterId") UUID semesterId,
			@Param("studentId") UUID studentId);

	/** Pour la synchronisation uniquement. */
	Optional<Semester> findByScodocFormsemestreId(long scodocFormsemestreId);

}
