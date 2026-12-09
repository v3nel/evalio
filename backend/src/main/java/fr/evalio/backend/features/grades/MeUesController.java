package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.grades.dto.UeDetailDto;
import fr.evalio.backend.features.grades.dto.UeSummaryDto;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * UE de l'étudiant connecté : {@code GET /api/me/ues?semesterId=} ({@code UeSummary[]}) et
 * {@code GET /api/me/ues/{ueId}} ({@code UeDetail}) de {@code types.ts}.
 *
 * <p>
 * L'étudiant vient du principal, jamais de l'URL. Semestre ou UE inconnu <strong>ou</strong> non suivi par l'étudiant :
 * 404 identique. {@code semesterId} absent ou mal formé, identifiant mal formé : 400.
 */
@RestController
@RequestMapping("/api/me/ues")
public class MeUesController {

	private final UeQueryService ues;

	public MeUesController(UeQueryService ues) {
		this.ues = ues;
	}

	@GetMapping
	public List<UeSummaryDto> list(@AuthenticationPrincipal EvalioPrincipal me, @RequestParam UUID semesterId) {
		return ues.list(semesterId, me.requireStudentId());
	}

	@GetMapping("/{ueId}")
	public UeDetailDto detail(@AuthenticationPrincipal EvalioPrincipal me, @PathVariable UUID ueId) {
		return ues.detail(ueId, me.requireStudentId());
	}

}
