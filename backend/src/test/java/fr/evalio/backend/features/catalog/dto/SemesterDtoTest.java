package fr.evalio.backend.features.catalog.dto;

import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Contrat avec le front : {@link SemesterDto} = {@code Semester} de {@code packages/shared/src/types.ts}. */
class SemesterDtoTest {

	/**
	 * Recopié de {@code interface Semester} ({@code packages/shared/src/types.ts}, branche
	 * {@code ven-302/web-ecrans-figma-api-reelle}), dans l'ordre. À mettre à jour en même temps que {@code types.ts}.
	 */
	private static final List<String> SEMESTER_FIELDS = List.of(
			"id", "code", "label", "academicYear", "startDate", "endDate", "isCurrent");

	@Test
	void fieldNamesMatchTypesTs() {
		List<String> components = Arrays.stream(SemesterDto.class.getRecordComponents())
			.map(RecordComponent::getName)
			.toList();

		assertThat(components).containsExactlyElementsOf(SEMESTER_FIELDS);
	}

	@Test
	void jsonKeysMatchTypesTsWithIsoDates() {
		// Mapper de base de Jackson 3 : Spring Boot lui ajoute seulement des réglages (dates ISO, pas de timestamps).
		SemesterDto dto = new SemesterDto(UUID.fromString("2f0e6a52-6c1e-4d0b-9a57-3c1f4f1d2e11"), "S4", "Semestre 4",
				"2026-2027", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 6, 30), true);

		JsonNode json = JsonMapper.builder().build().valueToTree(dto);

		assertThat(json.propertyNames()).containsExactlyElementsOf(SEMESTER_FIELDS);
		assertThat(json.get("isCurrent").booleanValue()).isTrue();
		assertThat(json.get("startDate").asString()).isEqualTo("2027-02-01");
		assertThat(json.get("endDate").asString()).isEqualTo("2027-06-30");
	}

}
