package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.catalog.dto.SearchHitDto;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me/search?q=&semesterId=} : recherche par code ou titre dans les UE, ressources et SAÉ d'un semestre
 * de l'étudiant connecté ({@code SearchHit[]} de {@code types.ts}), insensible à la casse et aux accents, 20 résultats
 * au plus.
 *
 * <p>
 * L'étudiant vient du principal, jamais de l'URL. {@code q} de 2 à 100 caractères (et au moins 2 une fois les espaces
 * de bord retirés), {@code semesterId} obligatoire : sinon 400. Semestre inconnu <strong>ou</strong> non suivi : 404.
 * Ne renvoie ni note ni donnée d'un autre étudiant, seulement le catalogue.
 */
@RestController
@Validated
public class MeSearchController {

	private final SearchService search;

	public MeSearchController(SearchService search) {
		this.search = search;
	}

	@GetMapping("/api/me/search")
	public List<SearchHitDto> search(@AuthenticationPrincipal EvalioPrincipal me,
			@RequestParam @Size(min = 2, max = 100) String q, @RequestParam UUID semesterId) {
		return search.search(q, semesterId, me.requireStudentId());
	}

}
