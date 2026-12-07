package fr.evalio.backend.common.dto;

import java.util.List;

import org.springframework.data.domain.Page;

/**
 * Une page de résultats, au format JSON stable de l'API.
 *
 * <p>On ne sérialise pas directement la {@link Page} de Spring Data ({@code PageImpl}) : son format JSON n'est pas
 * garanti (Spring Data l'annonce par un avertissement) et expose des détails internes ({@code pageable}, {@code sort},
 * {@code first}…). Ce record fixe le contrat avec le front.
 *
 * @param content       éléments de la page
 * @param page          numéro de la page, à partir de 0
 * @param size          taille de page demandée (après plafonnement à {@code spring.data.web.pageable.max-page-size})
 * @param totalElements nombre total d'éléments, toutes pages confondues
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {

	public PageResponse {
		content = List.copyOf(content);
	}

	public static <T> PageResponse<T> of(Page<T> page) {
		return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
	}

}
