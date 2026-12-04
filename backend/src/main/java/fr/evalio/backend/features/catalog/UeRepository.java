package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UeRepository extends JpaRepository<Ue, UUID> {

	/** L'UE, seulement si l'étudiant est inscrit à son semestre. */
	@Query("""
			select u from Ue u
			where u.id = :ueId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId
			                and e.id.semesterId = u.semester.id)
			""")
	Optional<Ue> findUeForStudent(@Param("ueId") UUID ueId, @Param("studentId") UUID studentId);

	/** UE d'un semestre, vide si l'étudiant n'y est pas inscrit. */
	@Query("""
			select u from Ue u
			where u.semester.id = :semesterId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId
			                and e.id.semesterId = :semesterId)
			order by u.position, u.code
			""")
	List<Ue> findBySemesterForStudent(@Param("semesterId") UUID semesterId, @Param("studentId") UUID studentId);

}
