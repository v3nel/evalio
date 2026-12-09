package fr.evalio.backend.features.user;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	Optional<AppUser> findByCasUid(String casUid);

	/** Vrai si un compte est déjà lié à cet étudiant ({@code app_user.student_id} est unique). */
	boolean existsByStudentId(UUID studentId);

	/**
	 * Connexion précédente du compte lié à cet étudiant ; vide si le compte n'existe pas <strong>ou</strong> s'il
	 * n'a jamais eu de connexion précédente (première connexion) : les deux cas se traitent pareil.
	 */
	@Query("select u.previousLoginAt from AppUser u where u.studentId = :studentId")
	Optional<Instant> findPreviousLoginAtByStudentId(@Param("studentId") UUID studentId);

	/** Nombre de comptes liés à un étudiant ({@code /api/admin/status}). */
	long countByStudentIdIsNotNull();

}
