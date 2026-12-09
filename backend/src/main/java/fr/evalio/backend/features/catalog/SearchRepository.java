package fr.evalio.backend.features.catalog;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.features.catalog.dto.SearchHitDto;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Recherche dans le catalogue (UE, ressources, SAÉ) d'un semestre. Requête native : un {@code UNION} de deux tables
 * et la fonction {@code unaccent} (extension PostgreSQL activée par {@code V6__unaccent.sql}) n'ont pas d'équivalent
 * JPQL. Ne touche ni aux notes ni aux étudiants : seulement {@code ue} et {@code module}.
 */
@Repository
public class SearchRepository {

	/**
	 * Le motif est toujours un paramètre lié ({@code :pattern}), jamais concaténé. {@code escape '\'} : un
	 * {@code \%}, {@code \_} ou {@code \\} du motif est un caractère littéral (voir
	 * {@link SearchService#likePattern(String)}). {@code unaccent} des deux côtés + {@code ilike} : insensible aux
	 * accents et à la casse.
	 *
	 * <p>
	 * Tri : les correspondances de code d'abord, puis celles de titre seul ; ensuite par code, titre puis id pour un
	 * ordre total donc stable d'un appel à l'autre.
	 */
	private static final String SQL = """
			select id, kind, code, title
			from (
			    select id, 'ue' as kind, code, title from ue where semester_id = :semesterId
			    union all
			    select id, lower(kind) as kind, code, title from module where semester_id = :semesterId
			) hit
			where unaccent(code) ilike unaccent(:pattern) escape '\\'
			   or unaccent(title) ilike unaccent(:pattern) escape '\\'
			order by case when unaccent(code) ilike unaccent(:pattern) escape '\\' then 0 else 1 end,
			         code, title, id
			limit :limit
			""";

	private final NamedParameterJdbcTemplate jdbc;

	public SearchRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * @param pattern motif {@code LIKE} déjà échappé, avec ses {@code %} de début et de fin
	 */
	public List<SearchHitDto> search(UUID semesterId, String pattern, int limit) {
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("semesterId", semesterId)
			.addValue("pattern", pattern)
			.addValue("limit", limit);
		return jdbc.query(SQL, params,
				(rs, rowNum) -> new SearchHitDto(rs.getObject("id", UUID.class), rs.getString("kind"),
						rs.getString("code"), rs.getString("title")));
	}

}
