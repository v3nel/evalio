package fr.evalio.backend.features.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Émet le cookie {@code XSRF-TOKEN} que le front recopie dans l'en-tête {@code X-XSRF-TOKEN} de ses requêtes
 * POST/PUT/PATCH/DELETE. Route publique : le jeton est nécessaire avant même d'être connecté.
 */
@RestController
@Tag(name = "Authentification")
public class CsrfController {

	@GetMapping("/api/auth/csrf")
	@Operation(operationId = "getCsrfToken", summary = "Obtenir le jeton CSRF",
			description = "Pose le cookie `XSRF-TOKEN` à recopier dans l'en-tête `X-XSRF-TOKEN` des requêtes POST, PATCH, PUT et DELETE.")
	@SecurityRequirements
	@ApiResponse(responseCode = "204", description = "Cookie `XSRF-TOKEN` posé.")
	public ResponseEntity<Void> csrf(@Parameter(hidden = true) CsrfToken token) {
		// Le jeton est chargé paresseusement : le lire force sa génération et l'écriture du cookie.
		token.getToken();
		return ResponseEntity.noContent().build();
	}

}
