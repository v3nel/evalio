package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.features.catalog.dto.SearchHitDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recherche par code ou titre dans le catalogue d'un semestre de l'étudiant. La requête {@code q} est une saisie
 * utilisateur : elle n'est jamais journalisée ni concaténée dans le SQL.
 */
@Service
public class SearchService {

	/** Longueur minimale de la recherche, après suppression des espaces de bord. */
	static final int MIN_LENGTH = 2;

	/** Nombre maximal de résultats. */
	static final int LIMIT = 20;

	private final SemesterQueryService semesters;

	private final SearchRepository repository;

	public SearchService(SemesterQueryService semesters, SearchRepository repository) {
		this.semesters = semesters;
		this.repository = repository;
	}

	/**
	 * @throws fr.evalio.backend.common.error.NotFoundException 404 si le semestre est inconnu ou non suivi par
	 * l'étudiant
	 * @throws ApiException 400 {@code VALIDATION} s'il reste moins de {@value #MIN_LENGTH} caractères après
	 * suppression des espaces de bord
	 */
	@Transactional(readOnly = true)
	public List<SearchHitDto> search(String q, UUID semesterId, UUID studentId) {
		semesters.requireEnrolled(semesterId, studentId);
		String term = q == null ? "" : q.strip();
		if (term.codePointCount(0, term.length()) < MIN_LENGTH) {
			throw new ApiException(ErrorCode.VALIDATION,
					"La recherche doit contenir au moins " + MIN_LENGTH + " caractères.");
		}
		return repository.search(semesterId, likePattern(term), LIMIT);
	}

	/**
	 * Motif {@code LIKE} « contient {@code term} » où {@code term} est pris littéralement : {@code \}, {@code %} et
	 * {@code _} sont précédés de {@code \} (le {@code escape '\'} de la requête). Sans cet échappement, taper
	 * {@code %} ou {@code _} ferait correspondre toute ligne (jokers {@code LIKE}).
	 */
	static String likePattern(String term) {
		String escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}

}
