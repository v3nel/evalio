package fr.evalio.backend.features.admin;

import java.util.UUID;

import fr.evalio.backend.common.web.RequestIdFilter;
import fr.evalio.backend.features.sync.SyncReport;
import fr.evalio.backend.features.sync.SyncService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Exécute en arrière-plan un run de synchronisation manuel déjà créé par {@link SyncService#start} : le contrôleur
 * répond 202 avec l'id du run sans attendre la fin.
 *
 * <p>Bean à part du contrôleur : {@code @Async} passe par le proxy Spring, un appel interne serait synchrone.
 * Le MDC et le {@code SecurityContext} ne suivent pas dans le thread de l'exécuteur : l'id de l'admin (pseudonymisé,
 * jamais un nom ni le {@code cas_uid}) et le {@code requestId} de la requête HTTP sont passés en paramètres.
 */
@Component
public class AdminSyncLauncher {

	private static final Logger log = LoggerFactory.getLogger(AdminSyncLauncher.class);

	private final SyncService syncService;

	public AdminSyncLauncher(SyncService syncService) {
		this.syncService = syncService;
	}

	/**
	 * @param runId     run {@code RUNNING} créé par {@link SyncService#start}
	 * @param adminId   {@code app_user.id} de l'admin qui a lancé la sync (déjà enregistré dans {@code sync_run})
	 * @param requestId {@code requestId} de la requête HTTP qui a lancé la sync, recopié dans le MDC
	 */
	@Async
	public void launch(UUID runId, String adminId, @Nullable String requestId) {
		if (requestId != null) {
			MDC.put(RequestIdFilter.MDC_KEY, requestId);
		}
		MDC.put(SyncService.MDC_SYNC_RUN_ID, runId.toString());
		try {
			log.info("Synchronisation manuelle {} lancée par l'admin {}", runId, adminId);
			SyncReport report = syncService.execute(runId);
			log.info("Synchronisation manuelle {} terminée : {}", runId, report.status());
		}
		catch (RuntimeException ex) {
			// execute() ne lève rien pour une erreur de sync ; ceci ne devrait pas arriver. Type seulement (pas de
			// message, qui pourrait recopier une donnée personnelle), et pas de pile envoyée au gestionnaire @Async.
			log.error("Synchronisation manuelle {} interrompue : {}", runId, ex.getClass().getSimpleName());
		}
		finally {
			MDC.remove(SyncService.MDC_SYNC_RUN_ID);
			MDC.remove(RequestIdFilter.MDC_KEY);
		}
	}

}
