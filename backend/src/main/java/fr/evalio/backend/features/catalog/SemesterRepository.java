package fr.evalio.backend.features.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SemesterRepository extends JpaRepository<Semester, UUID> {

	/**
	 * Semestres auxquels l'étudiant est inscrit (quel que soit l'état d'inscription), du plus ancien au plus récent
	 * (égalité de date de début départagée par l'id pour un ordre stable). L'année universitaire est chargée dans la
	 * même requête ({@code join fetch}) : le libellé de l'année se lit sans requête supplémentaire (pas de N+1).
	 */
	@Query("""
			select s from Semester s
			join fetch s.academicYear
			where exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId and e.id.semesterId = s.id)
			order by s.startDate, s.id
			""")
	List<Semester> findForStudent(@Param("studentId") UUID studentId);

	/** Le semestre (année universitaire chargée), seulement si l'étudiant y est inscrit. */
	@Query("""
			select s from Semester s
			join fetch s.academicYear
			where s.id = :semesterId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId and e.id.semesterId = s.id)
			""")
	Optional<Semester> findSemesterForStudent(@Param("semesterId") UUID semesterId,
			@Param("studentId") UUID studentId);

	/** Pour la synchronisation uniquement. */
	Optional<Semester> findByScodocFormsemestreId(long scodocFormsemestreId);

	/** Pour la synchronisation uniquement. */
	@Query("select s.id from Semester s where s.scodocFormsemestreId = :formsemestreId")
	Optional<UUID> findIdByScodocFormsemestreId(@Param("formsemestreId") long formsemestreId);

	/**
	 * Upsert idempotent (issue 11) : la ligne n'est réécrite que si une valeur a changé ({@code is distinct from}).
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into semester (id, scodoc_formsemestre_id, academic_year_id, code, label, start_date, end_date,
			                      dept_acronym)
			values (gen_random_uuid(), :formsemestreId, :yearId, :code, :label, :startDate, :endDate, :deptAcronym)
			on conflict (scodoc_formsemestre_id) do update
			  set academic_year_id = excluded.academic_year_id, code = excluded.code, label = excluded.label,
			      start_date = excluded.start_date, end_date = excluded.end_date,
			      dept_acronym = excluded.dept_acronym
			  where (semester.academic_year_id, semester.code, semester.label, semester.start_date,
			         semester.end_date, semester.dept_acronym)
			        is distinct from (excluded.academic_year_id, excluded.code, excluded.label, excluded.start_date,
			                          excluded.end_date, excluded.dept_acronym)
			""", nativeQuery = true)
	int upsert(@Param("formsemestreId") long formsemestreId, @Param("yearId") UUID yearId,
			@Param("code") String code, @Param("label") String label, @Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate, @Param("deptAcronym") String deptAcronym);
}
