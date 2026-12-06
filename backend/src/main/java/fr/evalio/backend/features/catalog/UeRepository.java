package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

	/** Pour la synchronisation uniquement : toutes les UE du semestre, y compris celles d'un run précédent. */
	@Query("""
			select new fr.evalio.backend.features.catalog.CatalogRef(u.id, u.scodocUeId, u.code)
			from Ue u where u.semester.id = :semesterId
			""")
	List<CatalogRef> findRefsBySemester(@Param("semesterId") UUID semesterId);

	/** Upsert idempotent (issue 11) : réécrit la ligne seulement si une valeur a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into ue (id, semester_id, scodoc_ue_id, code, title, ects, position)
			values (gen_random_uuid(), :semesterId, :ueId, :code, :title, cast(:ects as numeric), cast(:position as int))
			on conflict (semester_id, scodoc_ue_id) do update
			  set code = excluded.code, title = excluded.title, ects = excluded.ects, position = excluded.position
			  where (ue.code, ue.title, ue.ects, ue.position)
			        is distinct from (excluded.code, excluded.title, excluded.ects, excluded.position)
			""", nativeQuery = true)
	int upsert(@Param("semesterId") UUID semesterId, @Param("ueId") long ueId, @Param("code") String code,
			@Param("title") String title, @Param("ects") BigDecimal ects, @Param("position") Integer position);
}
