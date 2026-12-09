package fr.evalio.backend.features.user;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserSettingsRepository extends JpaRepository<UserSettings, UUID> {

	/**
	 * Crée la ligne avec les valeurs par défaut de la base (system, false) si elle n'existe pas ; sans effet sinon.
	 * {@code ON CONFLICT DO NOTHING} rend l'appel idempotent et sûr sous GET concurrents : un {@code save()} ferait
	 * échouer l'un des deux avec une violation de clé primaire (et marquerait la transaction en rollback-only).
	 */
	@Modifying
	@Query(value = "insert into user_settings (user_id) values (:userId) on conflict (user_id) do nothing",
			nativeQuery = true)
	void insertDefaultsIfAbsent(@Param("userId") UUID userId);

	/**
	 * Relit la ligne en la verrouillant ({@code SELECT ... FOR UPDATE}) : deux {@code PATCH} concurrents (deux onglets)
	 * sur des champs différents s'exécutent l'un après l'autre. Sans verrou, Hibernate réécrit toutes les colonnes avec
	 * les valeurs lues, et le second écraserait la modification du premier.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from UserSettings s where s.userId = :userId")
	Optional<UserSettings> findByIdForUpdate(@Param("userId") UUID userId);

}
