package fr.evalio.backend.features.grades.dto;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import fr.evalio.backend.features.catalog.dto.SemesterDto;
import fr.evalio.backend.features.grades.DashboardService;
import fr.evalio.backend.features.grades.calc.Attention;
import fr.evalio.backend.features.grades.calc.EvolutionPoint;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrat avec le front : {@link DashboardDto} et {@link RecentGradeDto} reprennent {@code Dashboard} et
 * {@code RecentGrade} de {@code packages/shared/src/types.ts}, et les types du calcul {@link EvolutionPoint} et
 * {@link Attention} ont les champs de {@code EvolutionPoint} et {@code Attention}.
 */
class DashboardDtoTest {

	// Recopiés de packages/shared/src/types.ts (branche ven-302/web-ecrans-figma-api-reelle), dans l'ordre. À mettre
	// à jour en même temps que types.ts.

	private static final List<String> DASHBOARD_FIELDS = List.of(
			"semester", "overallAverage", "ueAverages", "recentGrades", "lastSyncAt", "source", "evolution",
			"attention");

	private static final List<String> RECENT_GRADE_FIELDS = List.of(
			"evaluationId", "moduleId", "moduleCode", "moduleTitle", "evaluationTitle", "type", "date", "grade",
			"isNew");

	private static final List<String> EVOLUTION_POINT_FIELDS = List.of("date", "average");

	private static final List<String> ATTENTION_FIELDS = List.of("ueId", "ueCode", "pointsMissing");

	/** {@code GradeValue} de types.ts (voir {@code ModuleDtoTest}) : {@code RecentGrade.grade} en est une. */
	private static final List<String> GRADE_VALUE_FIELDS = List.of("status", "score", "maxScore");

	/** {@code Dashboard.source} de types.ts : {@code 'SCODOC'}. */
	private static final Set<String> SOURCES = Set.of("SCODOC");

	private static final JsonMapper MAPPER = JsonMapper.builder()
		.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
		.build();

	@Test
	void fieldNamesMatchTypesTs() {
		assertThat(names(DashboardDto.class)).containsExactlyElementsOf(DASHBOARD_FIELDS);
		assertThat(names(RecentGradeDto.class)).containsExactlyElementsOf(RECENT_GRADE_FIELDS);
		assertThat(names(EvolutionPoint.class)).containsExactlyElementsOf(EVOLUTION_POINT_FIELDS);
		assertThat(names(Attention.class)).containsExactlyElementsOf(ATTENTION_FIELDS);
		assertThat(names(GradeDto.class)).containsExactlyElementsOf(GRADE_VALUE_FIELDS);
	}

	@Test
	void sourceIsTheOnlyValueOfTypesTs() {
		assertThat(SOURCES).containsExactly(DashboardService.SOURCE);
	}

	@Test
	void jsonKeysAndTypesMatchTypesTs() {
		UUID semesterId = UUID.randomUUID();
		var recent = new RecentGradeDto(UUID.randomUUID(), UUID.randomUUID(), "R1.03", "Architecture des ordinateurs",
				"Représentation des données", "TP", LocalDate.of(2026, 11, 20),
				new GradeDto("NOTE", new BigDecimal("18.00"), new BigDecimal("20.00")), true);
		var ue = new UeSummaryDto(UUID.randomUUID(), "UE1.3", "Administrer", new BigDecimal("9.42"), "non_validee",
				new BigDecimal("5.0"));
		var dashboard = new DashboardDto(
				new SemesterDto(semesterId, "S1", "Semestre 1", "2026-2027", LocalDate.of(2026, 9, 1),
						LocalDate.of(2027, 1, 31), true),
				new BigDecimal("12.37"), List.of(ue), List.of(recent), Instant.parse("2026-11-20T13:32:00Z"), "SCODOC",
				List.of(new EvolutionPoint(LocalDate.of(2026, 11, 20), new BigDecimal("12.37"))),
				new Attention(ue.id().toString(), "UE1.3", new BigDecimal("0.58")));

		JsonNode json = MAPPER.valueToTree(dashboard);

		assertThat(json.propertyNames()).containsExactlyElementsOf(DASHBOARD_FIELDS);
		assertThat(json.get("semester").get("id").asString()).isEqualTo(semesterId.toString());
		assertThat(json.get("overallAverage").isNumber()).isTrue();
		assertThat(json.get("lastSyncAt").asString()).isEqualTo("2026-11-20T13:32:00Z");
		assertThat(json.get("source").asString()).isIn(SOURCES);
		JsonNode recentJson = json.get("recentGrades").get(0);
		assertThat(recentJson.propertyNames()).containsExactlyElementsOf(RECENT_GRADE_FIELDS);
		assertThat(recentJson.get("date").asString()).isEqualTo("2026-11-20");
		assertThat(recentJson.get("isNew").isBoolean()).isTrue();
		assertThat(recentJson.get("grade").propertyNames()).containsExactlyElementsOf(GRADE_VALUE_FIELDS);
		JsonNode pointJson = json.get("evolution").get(0);
		assertThat(pointJson.propertyNames()).containsExactlyElementsOf(EVOLUTION_POINT_FIELDS);
		assertThat(pointJson.get("date").asString()).isEqualTo("2026-11-20");
		assertThat(pointJson.get("average").isNumber()).isTrue();
		JsonNode attentionJson = json.get("attention");
		assertThat(attentionJson.propertyNames()).containsExactlyElementsOf(ATTENTION_FIELDS);
		assertThat(attentionJson.get("ueId").asString()).isEqualTo(ue.id().toString());
		assertThat(attentionJson.get("pointsMissing").decimalValue()).isEqualByComparingTo("0.58");
	}

	@Test
	void nullableFieldsAreWrittenAsNull() {
		// Champs « T | null » de types.ts : overallAverage, lastSyncAt (« string | null », VEN-289 point 4) et
		// attention. Présents avec la valeur null, pas omis ; recentGrades et evolution restent des tableaux.
		var dashboard = new DashboardDto(
				new SemesterDto(UUID.randomUUID(), "S1", "Semestre 1", "2026-2027", LocalDate.of(2026, 9, 1),
						LocalDate.of(2027, 1, 31), false),
				null, List.of(), List.of(), null, "SCODOC", List.of(), null);

		JsonNode json = MAPPER.valueToTree(dashboard);

		assertThat(json.propertyNames()).containsExactlyElementsOf(DASHBOARD_FIELDS);
		assertThat(json.get("overallAverage").isNull()).isTrue();
		assertThat(json.get("lastSyncAt").isNull()).isTrue();
		assertThat(json.get("attention").isNull()).isTrue();
		assertThat(json.get("ueAverages").isArray()).isTrue();
		assertThat(json.get("recentGrades").isArray()).isTrue();
		assertThat(json.get("evolution").isArray()).isTrue();
	}

	private static List<String> names(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
	}

}
