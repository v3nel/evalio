package fr.evalio.backend.features.sync;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Historique des synchronisations. */
public interface SyncRunRepository extends JpaRepository<SyncRun, UUID> {

	/** Le run le plus récent dans cet état ; avec {@code RUNNING}, le run en cours s'il existe. */
	Optional<SyncRun> findFirstByStatusOrderByStartedAtDesc(SyncStatus status);

	/** Le run le plus récent, quel que soit son état (en cours compris). */
	Optional<SyncRun> findFirstByOrderByStartedAtDesc();

	/** Le dernier run terminé dans l'un de ces états (ex. dernière synchro réussie pour {@code /api/admin/status}). */
	Optional<SyncRun> findFirstByStatusInOrderByFinishedAtDesc(Collection<SyncStatus> statuses);

}
