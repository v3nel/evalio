package fr.evalio.backend.features.grades.dto;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrat avec le front : les DTO de {@code GET /api/me/ressources} reprennent {@code UeContribution},
 * {@code GradeValue}, {@code Evaluation}, {@code ModuleSummary} et {@code ModuleDetail} de
 * {@code packages/shared/src/types.ts}.
 */
class ModuleDtoTest {

	// Recopiés de packages/shared/src/types.ts (branche ven-302/web-ecrans-figma-api-reelle), dans l'ordre. À mettre
	// à jour en même temps que types.ts. ModuleDetail extends ModuleSummary : les champs du résumé viennent d'abord.

	private static final List<String> UE_CONTRIBUTION_FIELDS = List.of("ueId", "code", "title", "coefficient");

	private static final List<String> GRADE_VALUE_FIELDS = List.of("status", "score", "maxScore");

	private static final List<String> EVALUATION_FIELDS = List.of(
			"id", "title", "type", "date", "coefficient", "grade", "isNew", "publishedAt", "weightInModule");

	private static final List<String> MODULE_SUMMARY_FIELDS = List.of(
			"id", "code", "title", "kind", "coefficient", "average", "ueContributions");

	private static final List<String> MODULE_DETAIL_FIELDS = List.of(
			"id", "code", "title", "kind", "coefficient", "average", "ueContributions",
			"semesterId", "evaluations", "countedEvaluations", "totalEvaluations", "absencesAsZero",
			"promotionAverage", "promotionCount", "weightedFormula");

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	@Test
	void fieldNamesMatchTypesTs() {
		assertThat(names(UeContributionDto.class)).containsExactlyElementsOf(UE_CONTRIBUTION_FIELDS);
		assertThat(names(GradeDto.class)).containsExactlyElementsOf(GRADE_VALUE_FIELDS);
		assertThat(names(EvaluationDto.class)).containsExactlyElementsOf(EVALUATION_FIELDS);
		assertThat(names(ModuleSummaryDto.class)).containsExactlyElementsOf(MODULE_SUMMARY_FIELDS);
		assertThat(names(ModuleDetailDto.class)).containsExactlyElementsOf(MODULE_DETAIL_FIELDS);
	}

	@Test
	void moduleDetailStartsWithModuleSummaryFields() {
		// ModuleDetail extends ModuleSummary côté TypeScript.
		assertThat(MODULE_DETAIL_FIELDS.subList(0, MODULE_SUMMARY_FIELDS.size()))
			.containsExactlyElementsOf(MODULE_SUMMARY_FIELDS);
	}

	@Test
	void jsonKeysAndNullsMatchTypesTs() {
		// Champs « T | null » de types.ts : présents avec la valeur null (pas omis), y compris dans un objet imbriqué.
		var grade = new GradeDto("ATT", null, new BigDecimal("20.00"));
		var evaluation = new EvaluationDto(UUID.randomUUID(), "Synthèse", "DS", null, new BigDecimal("3.00"), grade,
				false, null, null);
		var detail = new ModuleDetailDto(UUID.randomUUID(), "R1.03", "Architecture", "RESSOURCE",
				new BigDecimal("6.00"), null, List.of(), UUID.randomUUID(), List.of(evaluation), 0, 1, 0, null, 0,
				"Aucune note comptée");

		JsonNode json = MAPPER.valueToTree(detail);

		assertThat(json.propertyNames()).containsExactlyElementsOf(MODULE_DETAIL_FIELDS);
		assertThat(json.get("average").isNull()).isTrue();
		assertThat(json.get("promotionAverage").isNull()).isTrue();
		assertThat(json.get("promotionCount").intValue()).isZero();
		JsonNode evaluationJson = json.get("evaluations").get(0);
		assertThat(evaluationJson.propertyNames()).containsExactlyElementsOf(EVALUATION_FIELDS);
		assertThat(evaluationJson.get("date").isNull()).isTrue();
		assertThat(evaluationJson.get("publishedAt").isNull()).isTrue();
		assertThat(evaluationJson.get("weightInModule").isNull()).isTrue();
		assertThat(evaluationJson.get("isNew").isBoolean()).isTrue();
		assertThat(evaluationJson.get("grade").propertyNames()).containsExactlyElementsOf(GRADE_VALUE_FIELDS);
		assertThat(evaluationJson.get("grade").get("score").isNull()).isTrue();
	}

	@Test
	void datesAndInstantsAreIso8601() {
		JsonMapper mapper = JsonMapper.builder()
			.disable(tools.jackson.databind.cfg.DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
			.build();
		var evaluation = new EvaluationDto(UUID.randomUUID(), "TP", "TP", LocalDate.of(2026, 11, 12),
				BigDecimal.ONE, new GradeDto("NOTE", new BigDecimal("11.00"), new BigDecimal("20.00")), true,
				Instant.parse("2026-11-12T15:00:00Z"), new BigDecimal("0.2000"));

		JsonNode json = mapper.valueToTree(evaluation);

		assertThat(json.get("date").asString()).isEqualTo("2026-11-12");
		assertThat(json.get("publishedAt").asString()).isEqualTo("2026-11-12T15:00:00Z");
		assertThat(json.get("isNew").booleanValue()).isTrue();
	}

	private static List<String> names(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
	}

}
