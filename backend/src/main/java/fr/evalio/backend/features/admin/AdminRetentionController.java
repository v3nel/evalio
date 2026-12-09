package fr.evalio.backend.features.admin;

import java.util.regex.Pattern;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.retention.PurgeReport;
import fr.evalio.backend.features.retention.RetentionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Purge RGPD à la main : compter ({@code dryRun=true}, par défaut) puis supprimer ({@code dryRun=false}) une année
 * dont la date de purge est atteinte. Le job planifié fait la même chose tous les jours ({@code RetentionJob}) ;
 * ceci sert à vérifier avant (dry-run) et à rattraper un retard.
 *
 * <p>
 * Deux barrières : la règle d'URL {@code /api/admin/**} de la {@code SecurityFilterChain} et {@code @PreAuthorize}
 * ici (défense en profondeur). CSRF obligatoire (POST). L'action est journalisée par {@link RetentionService}.
 */
@RestController
@RequestMapping("/api/admin/retention")
@Tag(name = "Administration")
@ProtectedApi
@PreAuthorize("hasRole('ADMIN')")
public class AdminRetentionController {

	private static final Pattern LABEL = Pattern.compile("\\d{4}-\\d{4}");

	private final RetentionService retentionService;

	public AdminRetentionController(RetentionService retentionService) {
		this.retentionService = retentionService;
	}

	/**
	 * @param academicYear libellé de l'année, « 2026-2027 »
	 * @param dryRun {@code true} par défaut : un oubli du paramètre ne doit jamais supprimer de données (une purge est
	 * irréversible). Pour supprimer, {@code dryRun=false} doit être écrit noir sur blanc.
	 * @return 200 avec les compteurs ; 404 si l'année est inconnue (ou déjà purgée) ; 409 si elle n'est pas encore
	 * close, ou si une synchronisation est en cours (purge réelle)
	 */
	@PostMapping("/purge")
	@Operation(operationId = "purgeAcademicYear", summary = "Purge RGPD d'une année universitaire",
			description = "`dryRun=true` (défaut) compte sans rien supprimer ; `dryRun=false` supprime, de façon irréversible. Exige le jeton CSRF.")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	@ApiResponse(responseCode = "404", ref = "NotFound")
	@ApiResponse(responseCode = "409", ref = "Conflict")
	public PurgeReport purge(@AuthenticationPrincipal EvalioPrincipal admin, @RequestParam String academicYear,
			@RequestParam(defaultValue = "true") boolean dryRun) {
		if (!LABEL.matcher(academicYear).matches()) {
			throw new ApiException(ErrorCode.VALIDATION, HttpStatus.BAD_REQUEST,
					"Année universitaire invalide (format attendu : 2026-2027)", null);
		}
		return retentionService.purge(academicYear, dryRun, admin.userId());
	}

}
