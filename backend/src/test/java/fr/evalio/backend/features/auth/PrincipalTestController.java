package fr.evalio.backend.features.auth;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contrôleur de test qui se comporte comme les futurs contrôleurs {@code /api/me/**} : le {@code studentId} vient du
 * principal ({@link EvalioPrincipal#requireStudentId()}), jamais de l'URL. {@code @Hidden} : ses routes de test ne
 * doivent jamais apparaître dans {@code docs/openapi.json}.
 */
@Hidden
@RestController
public class PrincipalTestController {

	/**
	 * Sous {@code /api/me/**} (mêmes règles d'accès que les vrais contrôleurs : {@code ROLE_STUDENT}, 403
	 * {@code STUDENT_NOT_FOUND}), sans entrer en conflit avec {@code GET /api/me} ({@code MeController}).
	 */
	public static final String PATH = "/api/me/test-principal";

	@GetMapping(PATH)
	public Me me(@AuthenticationPrincipal EvalioPrincipal me) {
		return new Me(me.userId(), me.requireStudentId(),
				me.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
	}

	@GetMapping("/api/admin/test-ping")
	public String ping() {
		return "pong";
	}

	public record Me(UUID userId, UUID studentId, List<String> roles) {
	}

}
