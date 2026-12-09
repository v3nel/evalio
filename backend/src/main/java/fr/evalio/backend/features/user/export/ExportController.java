package fr.evalio.backend.features.user.export;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import fr.evalio.backend.common.audit.AuditLogger;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.featureflags.FeatureFlag;
import fr.evalio.backend.featureflags.FeatureFlags;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me/export} : téléchargement de toutes les données du compte connecté (droit d'accès RGPD), en pièce
 * jointe JSON {@code evalio-export-<yyyy-MM-dd>.json} (date de l'horloge de l'application, fuseau Europe/Paris).
 *
 * <ul>
 * <li><strong>Flag {@code grades-export}</strong> désactivé : 404, avant tout autre traitement. 404 et non 403 : tant
 * que la fonctionnalité n'est pas ouverte, la route est « inexistante » pour le client, comme pour une URL inconnue ; un
 * 403 révélerait qu'elle existe et que seule une permission manque.</li>
 * <li><strong>Accès</strong> : tout utilisateur connecté (voir {@code SecurityConfig#ME_EXPORT_PATH}), y compris sans
 * étudiant lié, qui reçoit alors un export réduit à son compte.</li>
 * <li><strong>Audit</strong> : une ligne {@code audit_log} {@code EXPORT} (cible {@code user:<uuid>}, sans détail) par
 * export réussi.</li>
 * <li>{@code Cache-Control: no-store} : le fichier contient des données personnelles, aucun cache ne le garde.</li>
 * </ul>
 */
@RestController
@Tag(name = "Profil")
@ApiResponse(responseCode = "401", ref = "Unauthorized")
public class ExportController {

	private final ExportService exportService;

	private final FeatureFlags featureFlags;

	private final AuditLogger auditLogger;

	private final Clock clock;

	public ExportController(ExportService exportService, FeatureFlags featureFlags, AuditLogger auditLogger,
			Clock clock) {
		this.exportService = exportService;
		this.featureFlags = featureFlags;
		this.auditLogger = auditLogger;
		this.clock = clock;
	}

	@GetMapping(value = "/api/me/export", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "exportData", summary = "Exporter mes données (droit d'accès RGPD)",
			description = "Toutes les données du compte, en pièce jointe JSON `evalio-export-<date>.json`. Ouvert à tout "
					+ "utilisateur connecté, journalisé dans l'audit. 404 tant que le flag `grades-export` est désactivé.")
	@ApiResponse(responseCode = "200", description = "Fichier JSON (en-tête `Content-Disposition: attachment`).")
	@ApiResponse(responseCode = "404", ref = "NotFound")
	public ResponseEntity<ExportDto> export(@AuthenticationPrincipal EvalioPrincipal me) {
		if (!featureFlags.isEnabled(FeatureFlag.GRADES_EXPORT)) {
			throw new NotFoundException("Export indisponible.");
		}
		ExportDto dto = exportService.export(me);
		// Après l'assemblage, avant la réponse : un export qui échoue n'est pas journalisé, et un journal qui échoue
		// n'envoie pas le fichier.
		auditLogger.record(me.userId(), AuditLogger.EXPORT, AuditLogger.userTarget(me.userId()), Map.of());
		String filename = "evalio-export-" + LocalDate.now(clock.withZone(TimeConfig.PARIS_ZONE)) + ".json";
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
			.cacheControl(CacheControl.noStore())
			.body(dto);
	}

}
