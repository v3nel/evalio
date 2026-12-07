package fr.evalio.backend.features.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	Optional<AppUser> findByCasUid(String casUid);

	/** Vrai si un compte est déjà lié à cet étudiant ({@code app_user.student_id} est unique). */
	boolean existsByStudentId(UUID studentId);

	/** Nombre de comptes liés à un étudiant ({@code /api/admin/status}). */
	long countByStudentIdIsNotNull();

}
