package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.grades.DashboardService.Revision;
import fr.evalio.backend.features.grades.dto.DashboardDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tableau de bord de l'étudiant connecté : {@code GET /api/me/dashboard?semesterId=} ({@code Dashboard} de
 * {@code types.ts}).
 *
 * <p>
 * L'étudiant vient du principal, jamais de l'URL. Semestre inconnu <strong>ou</strong> non suivi par l'étudiant : 404
 * identique. {@code semesterId} absent ou mal formé : 400.
 *
 * <p>
 * <strong>{@code ETag}</strong> : la réponse porte un {@code ETag} dérivé de {@code lastSyncAt} (voir
 * {@link Revision#etag}) et {@code Cache-Control: no-cache, private}. Le navigateur garde la réponse et la
 * revalide avec {@code If-None-Match} à chaque appel : si rien n'a changé, 304 sans corps et sans charger les notes
 * (quatre requêtes SQL). Aucun code front : le {@code fetch} du navigateur fait la revalidation et rejoue le corps
 * en cache. {@code private} car la réponse est propre à un compte ; {@code no-cache} (et non {@code no-store}, que
 * Spring Security poserait sinon) pour que le cache serve mais revalide toujours.
 */
@RestController
@RequestMapping("/api/me/dashboard")
@Tag(name = "Notes")
@ProtectedApi
public class MeDashboardController {

	private static final CacheControl CACHE_CONTROL = CacheControl.noCache().cachePrivate();

	private final DashboardService dashboard;

	public MeDashboardController(DashboardService dashboard) {
		this.dashboard = dashboard;
	}

	@GetMapping
	@Operation(operationId = "getDashboard", summary = "Tableau de bord d'un semestre",
			description = "Tout l'accueil en un appel. Porte un `ETag` : renvoyez-le dans `If-None-Match` pour obtenir 304.")
	@ApiResponse(responseCode = "200", description = "OK")
	@ApiResponse(responseCode = "304", description = "Inchangé depuis la dernière synchronisation (corps vide).",
			content = @Content)
	@ApiResponse(responseCode = "400", ref = "BadRequest")
	@ApiResponse(responseCode = "404", ref = "NotFound")
	public ResponseEntity<DashboardDto> dashboard(@AuthenticationPrincipal EvalioPrincipal me,
			@RequestParam UUID semesterId, @RequestHeader HttpHeaders requestHeaders) {
		UUID studentId = me.requireStudentId();
		Revision revision = dashboard.revision(semesterId, studentId);
		String etag = revision.etag(studentId);
		if (matches(requestHeaders.getIfNoneMatch(), etag)) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).cacheControl(CACHE_CONTROL).eTag(etag).build();
		}
		return ResponseEntity.ok()
			.cacheControl(CACHE_CONTROL)
			.eTag(etag)
			.body(dashboard.dashboard(revision, studentId));
	}

	/** Comparaison faible de {@code If-None-Match} (RFC 9110 §13.1.2) : {@code W/} et guillemets ignorés. */
	private static boolean matches(List<String> ifNoneMatch, String etag) {
		return ifNoneMatch.stream().anyMatch(candidate -> candidate.equals("*") || opaque(candidate).equals(etag));
	}

	private static String opaque(String entityTag) {
		String value = entityTag.strip();
		if (value.startsWith("W/")) {
			value = value.substring(2);
		}
		return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")
				? value.substring(1, value.length() - 1) : value;
	}

}
