package fr.evalio.backend.features.catalog;

import java.util.List;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.catalog.dto.SemesterDto;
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
public class MeSemestersController {

	private final SemesterQueryService semesters;

	public MeSemestersController(SemesterQueryService semesters) {
		this.semesters = semesters;
	}

	@GetMapping("/api/me/semesters")
	public List<SemesterDto> semesters(@AuthenticationPrincipal EvalioPrincipal me) {
		return semesters.semestersOf(me.requireStudentId());
	}

}
