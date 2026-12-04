package fr.evalio.backend.features.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Émet le cookie {@code XSRF-TOKEN} que le front recopie dans l'en-tête {@code X-XSRF-TOKEN} de ses requêtes
 * POST/PUT/PATCH/DELETE. Route publique : le jeton est nécessaire avant même d'être connecté.
 */
@RestController
public class CsrfController {

	@GetMapping("/api/auth/csrf")
	public ResponseEntity<Void> csrf(CsrfToken token) {
		// Le jeton est chargé paresseusement : le lire force sa génération et l'écriture du cookie.
		token.getToken();
		return ResponseEntity.noContent().build();
	}

}
