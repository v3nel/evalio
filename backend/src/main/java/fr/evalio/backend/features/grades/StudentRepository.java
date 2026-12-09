package fr.evalio.backend.features.grades;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentRepository extends JpaRepository<Student, UUID> {

	Optional<Student> findByScodocEtudid(long scodocEtudid);

	Optional<Student> findByNip(String nip);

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
