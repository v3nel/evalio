package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

	/** Pour la synchronisation uniquement : tous les modules du semestre, y compris ceux d'un run précédent. */
	@Query("""
			select new fr.evalio.backend.features.catalog.CatalogRef(m.id, m.scodocModuleimplId, m.code)
			from Module m where m.semester.id = :semesterId
			""")
	List<CatalogRef> findRefsBySemester(@Param("semesterId") UUID semesterId);

	/** Upsert idempotent (issue 11) : réécrit la ligne seulement si une valeur a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into module (id, semester_id, scodoc_moduleimpl_id, code, title, kind, position)
			values (gen_random_uuid(), :semesterId, :moduleimplId, :code, :title, :kind, cast(:position as int))
			on conflict (semester_id, scodoc_moduleimpl_id) do update
			  set code = excluded.code, title = excluded.title, kind = excluded.kind, position = excluded.position
			  where (module.code, module.title, module.kind, module.position)
			        is distinct from (excluded.code, excluded.title, excluded.kind, excluded.position)
			""", nativeQuery = true)
	int upsert(@Param("semesterId") UUID semesterId, @Param("moduleimplId") long moduleimplId,
			@Param("code") String code, @Param("title") String title, @Param("kind") String kind,
			@Param("position") Integer position);
}
