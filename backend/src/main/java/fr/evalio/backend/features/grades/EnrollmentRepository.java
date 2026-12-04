package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRepository extends JpaRepository<Enrollment, EnrollmentId> {

	@Query("select e from Enrollment e where e.id.studentId = :studentId")
	List<Enrollment> findByStudent(@Param("studentId") UUID studentId);

	boolean existsByIdStudentIdAndIdSemesterId(UUID studentId, UUID semesterId);

}
