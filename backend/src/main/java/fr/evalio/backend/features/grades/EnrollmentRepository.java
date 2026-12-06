package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRepository extends JpaRepository<Enrollment, EnrollmentId> {

	@Query("select e from Enrollment e where e.id.studentId = :studentId")
	List<Enrollment> findByStudent(@Param("studentId") UUID studentId);

	boolean existsByIdStudentIdAndIdSemesterId(UUID studentId, UUID semesterId);

	/** Upsert idempotent (issue 11) : réécrit la ligne seulement si le groupe ou l'état a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into enrollment (student_id, semester_id, group_label, state)
			values (:studentId, :semesterId, :groupLabel, :state)
			on conflict (student_id, semester_id) do update
			  set group_label = excluded.group_label, state = excluded.state
			  where (enrollment.group_label, enrollment.state)
			        is distinct from (excluded.group_label, excluded.state)
			""", nativeQuery = true)
	int upsert(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId,
			@Param("groupLabel") String groupLabel, @Param("state") String state);

}
