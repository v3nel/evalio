package fr.evalio.backend.features.grades;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.grades.dto.ModuleDetailDto;
import fr.evalio.backend.features.grades.dto.ModuleSummaryDto;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Notes par ressource et SAÉ de l'étudiant connecté : {@code GET /api/me/ressources?semesterId=} ({@code
 * ModuleSummary[]}) et {@code GET /api/me/ressources/{id}} ({@code ModuleDetail}) de {@code types.ts}.
 *
 * <p>
 * L'étudiant vient du principal, jamais de l'URL. Semestre ou module inconnu <strong>ou</strong> non suivi par
 * l'étudiant : 404 identique. {@code semesterId} absent ou mal formé, identifiant mal formé : 400.
 */
@RestController
@RequestMapping("/api/me/ressources")
public class MeModulesController {

	private final ModuleQueryService modules;

	public MeModulesController(ModuleQueryService modules) {
		this.modules = modules;
	}

	@GetMapping
	public List<ModuleSummaryDto> list(@AuthenticationPrincipal EvalioPrincipal me, @RequestParam UUID semesterId) {
		return modules.list(semesterId, me.requireStudentId());
	}

	@GetMapping("/{id}")
	public ModuleDetailDto detail(@AuthenticationPrincipal EvalioPrincipal me, @PathVariable UUID id) {
		return modules.detail(id, me.requireStudentId());
	}

}
