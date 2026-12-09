package fr.evalio.backend.features.user;

import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.user.dto.StudentProfileDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me} : profil de l'étudiant connecté ({@code StudentProfile} de {@code types.ts}). Sert aussi de test
 * « suis-je connecté ? » au front ({@code RequireAuth}) : 401 si anonyme, 403 {@code STUDENT_NOT_FOUND} si le compte
 * n'est lié à aucun étudiant (règle {@code hasRole("STUDENT")} de {@code SecurityConfig}).
 *
 * <p>
 * Règles communes à toutes les routes {@code /api/me/**} :
 * <ul>
 * <li>l'étudiant vient <strong>toujours</strong> du principal ({@link EvalioPrincipal#requireStudentId()}), jamais de
 * l'URL ni du corps : un étudiant ne peut pas demander les données d'un autre ;</li>
 * <li>une ressource désignée dans l'URL qui n'appartient pas à l'étudiant donne <strong>404</strong>
 * ({@code NotFoundException}), pas 403, pour ne pas révéler qu'elle existe.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/me")
@Tag(name = "Profil")
@ProtectedApi
public class MeController {

	private final MeService meService;

	public MeController(MeService meService) {
		this.meService = meService;
	}

	@GetMapping
	@Operation(operationId = "getMe", summary = "Profil de l'étudiant connecté",
			description = "Sert aussi de test « suis-je connecté ? » : 401 si anonyme, 403 STUDENT_NOT_FOUND si le compte n'est lié à aucun étudiant.")
	@ApiResponse(responseCode = "200", description = "OK")
	public StudentProfileDto me(@AuthenticationPrincipal EvalioPrincipal me) {
		return meService.profile(me.requireStudentId());
	}

}
