package fr.evalio.backend.features.catalog;

import java.util.List;

import fr.evalio.backend.common.openapi.ProtectedApi;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.catalog.dto.SemesterDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me/semesters} : les semestres de l'étudiant connecté ({@code Semester[]} de {@code types.ts}), pour
 * le sélecteur de semestre et la page Semestres. Aucune inscription : {@code []} (200), pas 404.
 *
 * <p>
 * Modèle des routes {@code /api/me/**} suivantes : l'étudiant vient du principal, jamais de l'URL.
 */
@RestController
@Tag(name = "Semestres")
@ProtectedApi
public class MeSemestersController {

	private final SemesterQueryService semesters;

	public MeSemestersController(SemesterQueryService semesters) {
		this.semesters = semesters;
	}

	@GetMapping("/api/me/semesters")
	@Operation(operationId = "getSemesters", summary = "Semestres de l'étudiant",
			description = "Un semestre par inscription, triés par date de début ; `[]` si aucune inscription.")
	@ApiResponse(responseCode = "200", description = "OK")
	public List<SemesterDto> semesters(@AuthenticationPrincipal EvalioPrincipal me) {
		return semesters.semestersOf(me.requireStudentId());
	}

}
