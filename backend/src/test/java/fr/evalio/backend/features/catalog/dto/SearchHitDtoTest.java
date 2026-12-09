package fr.evalio.backend.features.catalog.dto;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Contrat avec le front : {@link SearchHitDto} = {@code SearchHit} de {@code packages/shared/src/types.ts}. */
class SearchHitDtoTest {

	/**
	 * Recopié de {@code interface SearchHit} ({@code packages/shared/src/types.ts}, branche
	 * {@code ven-302/web-ecrans-figma-api-reelle}), dans l'ordre. À mettre à jour en même temps que {@code types.ts}.
	 * {@code kind} y vaut {@code 'ue' | 'ressource' | 'sae'}.
	 */
	private static final List<String> SEARCH_HIT_FIELDS = List.of("id", "kind", "code", "title");

	@Test
	void fieldNamesMatchTypesTs() {
		List<String> components = Arrays.stream(SearchHitDto.class.getRecordComponents())
			.map(RecordComponent::getName)
			.toList();

		assertThat(components).containsExactlyElementsOf(SEARCH_HIT_FIELDS);
	}

	@Test
	void jsonKeysMatchTypesTs() {
		SearchHitDto dto = new SearchHitDto(UUID.fromString("2f0e6a52-6c1e-4d0b-9a57-3c1f4f1d2e11"), "ressource",
				"R1.01", "Initiation au développement");

		JsonNode json = JsonMapper.builder().build().valueToTree(dto);

		assertThat(json.propertyNames()).containsExactlyElementsOf(SEARCH_HIT_FIELDS);
		assertThat(json.get("kind").asString()).isEqualTo("ressource");
	}

}
