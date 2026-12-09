package fr.evalio.backend.features.admin;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import fr.evalio.backend.common.audit.AuditLogger;
import fr.evalio.backend.common.dto.PageResponse;
import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.common.web.RequestIdFilter;
import fr.evalio.backend.features.admin.dto.StartSyncResponse;
import fr.evalio.backend.features.admin.dto.SyncRunDto;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.sync.SyncService;
import fr.evalio.backend.features.sync.SyncTrigger;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.MDC;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Synchronisation à la main et historique des runs, pour exploiter Evalio sans accès SSH.
 *
 * <p>Deux barrières : la règle d'URL {@code /api/admin/**} de la {@code SecurityFilterChain} et
 * {@code @PreAuthorize} ici (défense en profondeur).
 */
@RestController
@RequestMapping("/api/admin/sync")
@Tag(name = "Administration")
@ProtectedApi
@PreAuthorize("hasRole('ADMIN')")
public class AdminSyncController {

	/** Propriétés de {@code SyncRun} autorisées pour {@code ?sort=} (pas de tri sur {@code triggered_by}). */
	private static final Set<String> SORTABLE = Set.of("startedAt", "finishedAt", "status", "trigger");

	private final SyncService syncService;

	private final AdminSyncLauncher launcher;

	private final SyncRunRepository runs;

	private final AuditLogger audit;

	public AdminSyncController(SyncService syncService, AdminSyncLauncher launcher, SyncRunRepository runs,
			AuditLogger audit) {
		this.syncService = syncService;
		this.launcher = launcher;
		this.runs = runs;
		this.audit = audit;
	}

	/**
	 * Lance une synchronisation en arrière-plan. Le run est créé avant de répondre (202 avec son id) : {@code start}
	 * prend le verrou, 409 {@code SYNC_RUNNING} si une synchronisation est déjà en cours.
	 */
	@PostMapping
	@Operation(operationId = "startSync", summary = "Lancer une synchronisation ScoDoc",
			description = "Démarre en arrière-plan ; suivre le run avec l'en-tête `Location`. Exige le jeton CSRF.")
	@ApiResponse(responseCode = "202", description = "Run créé (`RUNNING`).")
	@ApiResponse(responseCode = "409", ref = "Conflict")
	public ResponseEntity<StartSyncResponse> start(@AuthenticationPrincipal EvalioPrincipal admin) {
		String adminId = admin.userId().toString();
		UUID runId = syncService.start(SyncTrigger.MANUAL, adminId);
		try {
			audit.record(admin.userId(), AuditLogger.SYNC_TRIGGERED, AuditLogger.syncRunTarget(runId), Map.of());
			launcher.launch(runId, adminId, MDC.get(RequestIdFilter.MDC_KEY));
		}
		catch (RuntimeException ex) {
			// Audit ou lancement impossible : on ne laisse pas un run RUNNING qui bloquerait les syncs 30 minutes.
			syncService.abandon(runId, ex);
			throw ex;
		}
		return ResponseEntity.accepted()
			.location(URI.create("/api/admin/sync/runs/" + runId))
			.body(new StartSyncResponse(runId));
	}

	/** Historique, du plus récent au plus ancien par défaut ({@code ?page=0&size=20}, 100 au plus). */
	@GetMapping("/runs")
	@Operation(operationId = "listSyncRuns", summary = "Historique des synchronisations")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	public PageResponse<SyncRunDto> runs(@ParameterObject @PageableDefault(size = 20, sort = "startedAt",
			direction = Sort.Direction.DESC) Pageable pageable) {
		return PageResponse.of(runs.findAll(restrictSort(pageable)).map(SyncRunDto::from));
	}

	@GetMapping("/runs/{id}")
	@Operation(operationId = "getSyncRun", summary = "Une synchronisation")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	@ApiResponse(responseCode = "404", ref = "NotFound")
	public SyncRunDto run(@PathVariable UUID id) {
		return runs.findById(id)
			.map(SyncRunDto::from)
			.orElseThrow(() -> new NotFoundException("Synchronisation introuvable"));
	}

	private static Pageable restrictSort(Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE.contains(order.getProperty())) {
				throw new ApiException(ErrorCode.VALIDATION, HttpStatus.BAD_REQUEST,
						"Tri non autorisé (startedAt, finishedAt, status ou trigger)", null);
			}
		}
		return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
	}

}
