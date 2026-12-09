package fr.evalio.backend.features.grades.dto;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import fr.evalio.backend.features.grades.calc.UeStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrat avec le front : les DTO de {@code GET /api/me/ues} reprennent {@code UeSummary}, {@code UeDetail} et
 * {@code UpcomingEvaluation} de {@code packages/shared/src/types.ts}, et {@code UeDetail.modules} est un
 * {@code ModuleSummary} plus {@code averageInUe}.
 */
class UeDtoTest {

	// Recopiés de packages/shared/src/types.ts (branche ven-302/web-ecrans-figma-api-reelle), dans l'ordre. À mettre
	// à jour en même temps que types.ts. UeDetail extends UeSummary : les champs du résumé viennent d'abord.

	private static final List<String> UE_SUMMARY_FIELDS = List.of("id", "code", "title", "average", "status", "ects");

	private static final List<String> UE_DETAIL_FIELDS = List.of(
			"id", "code", "title", "average", "status", "ects",
			"semesterId", "modules", "totalCoefficient", "weightedFormula", "upcomingEvaluations");

	private static final List<String> UPCOMING_EVALUATION_FIELDS = List.of(
			"id", "label", "date", "moduleId", "moduleCode", "moduleTitle", "moduleKind", "weightInModule",
			"ueCoefficient", "currentModuleAverage");

	/** {@code UeValidationStatus} de types.ts. */
	private static final Set<String> UE_VALIDATION_STATUS = Set.of("validee", "en_cours", "non_validee");

	/** {@code ModuleSummary} de types.ts (voir {@code ModuleDtoTest}) : {@code UeDetail.modules} en est un. */
	private static final List<String> MODULE_SUMMARY_FIELDS = List.of(
			"id", "code", "title", "kind", "coefficient", "average", "ueContributions");

	/** Seul ajout à {@code ModuleSummary} : {@code averageInUe} (issue 22, « Tu es en avance »), en dernier. */
	private static final List<String> UE_MODULE_FIELDS = List.of(
			"id", "code", "title", "kind", "coefficient", "average", "ueContributions", "averageInUe");

	private static final JsonMapper MAPPER = JsonMapper.builder()
		.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
		.build();

	@Test
	void fieldNamesMatchTypesTs() {
		assertThat(names(UeSummaryDto.class)).containsExactlyElementsOf(UE_SUMMARY_FIELDS);
		assertThat(names(UeDetailDto.class)).containsExactlyElementsOf(UE_DETAIL_FIELDS);
		assertThat(names(UpcomingEvaluationDto.class)).containsExactlyElementsOf(UPCOMING_EVALUATION_FIELDS);
	}

	@Test
	void ueDetailStartsWithUeSummaryFields() {
		// UeDetail extends UeSummary côté TypeScript.
		assertThat(UE_DETAIL_FIELDS.subList(0, UE_SUMMARY_FIELDS.size())).containsExactlyElementsOf(UE_SUMMARY_FIELDS);
	}

	@Test
	void ueModuleIsAModuleSummaryPlusAverageInUe() {
		assertThat(names(UeModuleDto.class)).containsExactlyElementsOf(UE_MODULE_FIELDS);
		assertThat(UE_MODULE_FIELDS.subList(0, MODULE_SUMMARY_FIELDS.size()))
			.containsExactlyElementsOf(MODULE_SUMMARY_FIELDS);
		assertThat(names(ModuleSummaryDto.class)).containsExactlyElementsOf(MODULE_SUMMARY_FIELDS);
	}

	@Test
	void statusValuesMatchUeValidationStatus() {
		assertThat(Arrays.stream(UeStatus.values()).map(Enum::name)).containsExactlyInAnyOrderElementsOf(
				UE_VALIDATION_STATUS);
	}

	@Test
	void jsonKeysAndNullsMatchTypesTs() {
		// Champs « T | null » de types.ts (average, currentModuleAverage) : présents avec la valeur null, pas omis.
		var upcoming = new UpcomingEvaluationDto(UUID.randomUUID(), "SAÉ1.03 · Soutenance finale",
				LocalDate.of(2026, 12, 15), UUID.randomUUID(), "SAÉ1.03", "Installation d'un poste", "SAE",
				new BigDecimal("0.5000"), new BigDecimal("8.00"), null);
		var module = new UeModuleDto(UUID.randomUUID(), "SAÉ1.03", "Installation d'un poste", "SAE",
				new BigDecimal("8.00"), null, List.of(), null);
		var detail = new UeDetailDto(UUID.randomUUID(), "UE1.3", "Administrer", null, "en_cours",
				new BigDecimal("8.0"), UUID.randomUUID(), List.of(module), new BigDecimal("8.00"),
				"Aucune moyenne d'UE publiée", List.of(upcoming));

		JsonNode json = MAPPER.valueToTree(detail);

		assertThat(json.propertyNames()).containsExactlyElementsOf(UE_DETAIL_FIELDS);
		assertThat(json.get("average").isNull()).isTrue();
		assertThat(json.get("status").asString()).isIn(UE_VALIDATION_STATUS);
		assertThat(json.get("ects").isNumber()).isTrue();
		JsonNode moduleJson = json.get("modules").get(0);
		assertThat(moduleJson.propertyNames()).containsExactlyElementsOf(UE_MODULE_FIELDS);
		assertThat(moduleJson.get("average").isNull()).isTrue();
		assertThat(moduleJson.get("averageInUe").isNull()).isTrue();
		JsonNode upcomingJson = json.get("upcomingEvaluations").get(0);
		assertThat(upcomingJson.propertyNames()).containsExactlyElementsOf(UPCOMING_EVALUATION_FIELDS);
		assertThat(upcomingJson.get("currentModuleAverage").isNull()).isTrue();
		assertThat(upcomingJson.get("date").asString()).isEqualTo("2026-12-15");
		assertThat(upcomingJson.get("moduleKind").asString()).isEqualTo("SAE");
	}

	@Test
	void summaryRebuildsTheUeSummaryPartOfTheDetail() {
		UUID id = UUID.randomUUID();
		var detail = new UeDetailDto(id, "UE1.1", "Réaliser", new BigDecimal("13.50"), "validee",
				new BigDecimal("10.0"), UUID.randomUUID(), List.of(), BigDecimal.ZERO, "x", List.of());

		assertThat(detail.summary())
			.isEqualTo(new UeSummaryDto(id, "UE1.1", "Réaliser", new BigDecimal("13.50"), "validee",
					new BigDecimal("10.0")));
		JsonNode summaryJson = MAPPER.valueToTree(detail.summary());
		assertThat(summaryJson.propertyNames()).containsExactlyElementsOf(UE_SUMMARY_FIELDS);
	}

	private static List<String> names(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
	}

}
