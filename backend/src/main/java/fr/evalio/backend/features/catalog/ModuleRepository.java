package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModuleRepository extends JpaRepository<Module, UUID> {

	/** Le module, seulement si l'étudiant est inscrit au semestre de ce module. */
	@Query("""
			select m from Module m
			where m.id = :moduleId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId
			                and e.id.semesterId = m.semester.id)
			""")
	Optional<Module> findModuleForStudent(@Param("moduleId") UUID moduleId, @Param("studentId") UUID studentId);

	/** Modules d'un semestre, vide si l'étudiant n'y est pas inscrit. */
	@Query("""
			select m from Module m
			where m.semester.id = :semesterId
			  and exists (select 1 from Enrollment e
			              where e.id.studentId = :studentId
			                and e.id.semesterId = :semesterId)
			order by m.position, m.code
			""")
	List<Module> findBySemesterForStudent(@Param("semesterId") UUID semesterId, @Param("studentId") UUID studentId);

}
