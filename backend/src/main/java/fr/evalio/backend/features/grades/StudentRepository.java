package fr.evalio.backend.features.grades;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentRepository extends JpaRepository<Student, UUID> {

	Optional<Student> findByScodocEtudid(long scodocEtudid);

	/** Liste : un NIP n'est unique qu'au sein d'un département ScoDoc. */
	List<Student> findByNip(String nip);

	/**
	 * Candidats au rattachement d'un compte CAS par NIP (issue 15, {@code StudentLinker}) : étudiants inscrits à au
	 * moins un semestre du département synchronisé, dont l'année universitaire n'a pas atteint sa date de purge (une
	 * ligne en attente de purge n'est plus rattachable). Plusieurs résultats = ambiguïté, à refuser.
	 */
	@Query("""
			select distinct s.id from Student s
			where s.nip = :nip
			  and s.academicYear.purgeOn > :today
			  and exists (select 1 from Enrollment e
			              where e.student = s and upper(e.semester.deptAcronym) = upper(:dept))
			""")
	List<UUID> findLinkableIdsByNip(@Param("nip") String nip, @Param("dept") String dept,
			@Param("today") LocalDate today);

	/** Comme {@link #findLinkableIdsByNip}, par e-mail exact insensible à la casse. */
	@Query("""
			select distinct s.id from Student s
			where lower(s.email) = lower(:email)
			  and s.academicYear.purgeOn > :today
			  and exists (select 1 from Enrollment e
			              where e.student = s and upper(e.semester.deptAcronym) = upper(:dept))
			""")
	List<UUID> findLinkableIdsByEmail(@Param("email") String email, @Param("dept") String dept,
			@Param("today") LocalDate today);

	/**
	 * Upsert idempotent (issue 11) : insère l'étudiant ou met à jour son identité. {@code academic_year_id} n'est pas
	 * mis à jour : l'étudiant reste rattaché à son année jusqu'à la purge annuelle.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into student (id, scodoc_etudid, nip, email, first_name, last_name, academic_year_id, last_synced_at)
			values (gen_random_uuid(), :etudid, :nip, :email, :firstName, :lastName, :yearId, now())
			on conflict (scodoc_etudid) do update
			  set nip = excluded.nip, email = excluded.email,
			      first_name = excluded.first_name, last_name = excluded.last_name,
			      last_synced_at = excluded.last_synced_at
			""", nativeQuery = true)
	int upsert(@Param("etudid") long etudid, @Param("nip") String nip, @Param("email") String email,
			@Param("firstName") String firstName, @Param("lastName") String lastName, @Param("yearId") UUID yearId);

	/** Pour la synchronisation : l'uuid Evalio de l'étudiant, sans charger l'entité. */
	@Query("select s.id from Student s where s.scodocEtudid = :etudid")
	Optional<UUID> findIdByScodocEtudid(@Param("etudid") long etudid);

}
