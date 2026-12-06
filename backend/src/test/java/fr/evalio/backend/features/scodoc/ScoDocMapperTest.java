package fr.evalio.backend.features.scodoc;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import fr.evalio.backend.features.catalog.EvaluationType;
import fr.evalio.backend.features.catalog.ModuleKind;
import fr.evalio.backend.features.grades.AverageScope;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.scodoc.ScoDocMapper.MappedGrade;
import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import fr.evalio.backend.features.scodoc.dto.GroupeDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeDto;
import fr.evalio.backend.features.sync.source.SourceAverage;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceEvaluation;
import fr.evalio.backend.features.sync.source.SourceGrade;
import fr.evalio.backend.features.sync.source.SourceModule;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import fr.evalio.backend.features.sync.source.SourceUe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class ScoDocMapperTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ScoDocMapper mapper = new ScoDocMapper();

	private ListAppender<ILoggingEvent> logs;

	@BeforeEach
	void captureLogs() {
		logs = new ListAppender<>();
		logs.start();
		mapperLogger().addAppender(logs);
	}

	@AfterEach
	void releaseLogs() {
		mapperLogger().detachAppender(logs);
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 1 · Statuts de note
	// ---------------------------------------------------------------------------------------------

	@ParameterizedTest
	@CsvSource({
			"14.50, NOTE, 14.50",
			"08.99, NOTE, 8.99",
			"0.00,  NOTE, 0.00",
			"20.00, NOTE, 20",
			"' 12.5 ', NOTE, 12.5",
			"ABS,   ABS,  ",
			"abs,   ABS,  ",
			"EXC,   ABJ,  ",
			"ATT,   ATT,  ",
			"XYZ,   ATT,  ",
			"20.01, ATT,  ",
			"-1.00, ATT,  ",
			"1e1,   ATT,  ",
	})
	void mapsGradeValues(String raw, GradeStatus expected, BigDecimal score) {
		MappedGrade grade = mapper.mapGrade(raw, TODAY.minusDays(10), TODAY).orElseThrow();

		assertThat(grade.status()).isEqualTo(expected);
		if (score == null) {
			assertThat(grade.score()).isNull();
		}
		else {
			assertThat(grade.score()).isEqualByComparingTo(score);
		}
	}

	@Test
	void zeroIsARealGradeDifferentFromAbs() {
		assertThat(mapper.mapGrade("0.00", TODAY, TODAY)).contains(new MappedGrade(GradeStatus.NOTE,
				new BigDecimal("0.00")));
		assertThat(mapper.mapGrade("ABS", TODAY, TODAY)).contains(new MappedGrade(GradeStatus.ABS, null));
	}

	@Test
	void tildeInThePastGivesNoGrade() {
		assertThat(mapper.mapGrade("~", TODAY.minusDays(1), TODAY)).isEmpty();
		assertThat(mapper.mapGrade("", TODAY.minusDays(1), TODAY)).isEmpty();
		assertThat(mapper.mapGrade(null, TODAY.minusDays(1), TODAY)).isEmpty();
	}

	@Test
	void tildeTodayInTheFutureOrWithoutDateIsPending() {
		MappedGrade pending = new MappedGrade(GradeStatus.ATT, null);
		assertThat(mapper.mapGrade("~", TODAY, TODAY)).contains(pending);
		assertThat(mapper.mapGrade("~", TODAY.plusDays(3), TODAY)).contains(pending);
		assertThat(mapper.mapGrade(" ~ ", null, TODAY)).contains(pending);
	}

	@Test
	void unknownCodeIsLoggedWithoutPersonalData() {
		mapper.mapGrade("XYZ", TODAY, TODAY);
		mapper.mapGrade("17.25 !", TODAY, TODAY);
		mapper.mapGrade("25.75", TODAY, TODAY);

		assertThat(logs.list).hasSize(3).allMatch(event -> event.getLevel() == Level.WARN);
		assertThat(logs.list.get(0).getFormattedMessage()).contains("XYZ");
		assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch(message -> message.contains("17.25") || message.contains("25.75"));
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 2 · Types, semestre, programme, coefficients et poids
	// ---------------------------------------------------------------------------------------------

	@ParameterizedTest
	@CsvSource({
			"TP noté n°2,                  TP",
			"tp2 : listes chaînées,        TP",
			"DS1,                          DS",
			"Ds de mi-semestre,            DS",
			"Rendu de projet,              PROJET",
			"PROJETS tutorés,              PROJET",
			"Soutenance,                   SOUTENANCE",
			"Soutenance de projet,         SOUTENANCE",
			"Output et entrées (contrôle), AUTRE",
			"Optimisation,                 AUTRE",
			"Evaluation-R101,              AUTRE",
			"'',                           AUTRE",
	})
	void mapsEvaluationTypes(String description, EvaluationType expected) {
		assertThat(mapper.mapType(description)).isEqualTo(expected);
	}

	@Test
	void nullDescriptionIsOther() {
		assertThat(mapper.mapType(null)).isEqualTo(EvaluationType.AUTRE);
	}

	@Test
	void mapsSemester() throws IOException {
		FormSemestreDto withDept = JSON.readValue("""
				{"id": 42, "titre": "BUT Info", "titre_num": "BUT Info semestre 3", "semestre_id": 3,
				 "annee_scolaire": 2026, "date_debut_iso": "2026-09-01", "date_fin_iso": "2027-01-31",
				 "etat": true, "departement": {"id": 2, "acronym": "INFO"}}
				""", FormSemestreDto.class);
		FormSemestreDto withoutDeptNorYear = JSON.readValue("""
				{"id": 43, "semestre_id": 2, "date_debut_iso": "2027-02-01", "date_fin_iso": "2027-06-30", "etat": true}
				""", FormSemestreDto.class);

		assertThat(mapper.mapSemester(withDept, "AUTRE")).isEqualTo(new SourceSemester(42, "S3", "Semestre 3",
				"2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31), "INFO"));
		SourceSemester s2 = mapper.mapSemester(withoutDeptNorYear, "RT");
		assertThat(s2.academicYear()).isEqualTo("2026-2027");
		assertThat(s2.deptAcronym()).isEqualTo("RT");
	}

	@Test
	void semesterWithoutDatesIsRejected() throws IOException {
		FormSemestreDto noDates = JSON.readValue("{\"id\": 7, \"semestre_id\": 1, \"etat\": true}",
				FormSemestreDto.class);

		assertThatThrownBy(() -> mapper.mapSemester(noDates, "INFO")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void mapsProgrammeWithModuleCoefficientsAndEvaluationWeights() throws IOException {
		SourceProgramme programme = mapper.mapProgramme(handBuiltProgramme(), handBuiltBulletin(true, true));

		// UE : codes = acronymes, ids = ue_id ; l'UE sport (type 1) est ignorée
		assertThat(programme.ues()).extracting(SourceUe::externalId, SourceUe::code, SourceUe::position)
			.containsExactly(tuple(11L, "UE1.1", 1),
					tuple(12L, "UE1.2", 2));
		assertThat(programme.ues().getFirst().ects()).isEqualByComparingTo("10");

		// modules : ids = moduleimpl_id, ressources puis SAÉ
		Map<String, SourceModule> modules = byCode(programme.modules(), SourceModule::code);
		assertThat(programme.modules()).extracting(SourceModule::code).containsExactly("R1.01", "R1.02", "SAE1.01");
		SourceModule r101 = modules.get("R1.01");
		assertThat(r101.externalId()).isEqualTo(101);
		assertThat(r101.kind()).isEqualTo(ModuleKind.RESSOURCE);
		assertThat(r101.position()).isEqualTo(1);
		// coefficient du module DANS L'UE : celui du bulletin (6) l'emporte sur le programme (5) ; UE sport ignorée
		assertThat(r101.coefficientByUeCode()).containsOnlyKeys("UE1.1", "UE1.2");
		assertThat(r101.coefficientByUeCode().get("UE1.1")).isEqualByComparingTo("6");
		assertThat(r101.coefficientByUeCode().get("UE1.2")).isEqualByComparingTo("2");
		// R1.02 n'a qu'un coefficient nul dans UE1.2 : il ne contribue qu'à UE1.1 (programme)
		assertThat(modules.get("R1.02").coefficientByUeCode()).containsOnlyKeys("UE1.1");
		assertThat(modules.get("SAE1.01").kind()).isEqualTo(ModuleKind.SAE);

		// évaluations : coefficient DANS LE MODULE, poids par UE (0 conservé), type ScoDoc brut
		Map<Long, SourceEvaluation> evaluations = byCode(programme.evaluations(), SourceEvaluation::externalId);
		assertThat(evaluations).containsOnlyKeys(1001L, 1002L, 1003L, 1004L, 1005L, 1006L, 2001L);
		SourceEvaluation ds = evaluations.get(1001L);
		assertThat(ds.moduleCode()).isEqualTo("R1.01");
		assertThat(ds.title()).isEqualTo("DS1 structures de contrôle");
		assertThat(ds.type()).isEqualTo(EvaluationType.DS);
		assertThat(ds.coefficient()).isEqualByComparingTo("2");
		assertThat(ds.date()).isEqualTo(LocalDate.of(2026, 10, 15));
		assertThat(ds.weightByUeCode()).containsOnlyKeys("UE1.1", "UE1.2");
		assertThat(ds.weightByUeCode().get("UE1.1")).isEqualByComparingTo("1.5");
		assertThat(ds.weightByUeCode().get("UE1.2")).isEqualByComparingTo("0");
		assertThat(ds.sourceType()).isZero();
		assertThat(evaluations.get(1002L).date()).isEqualTo(LocalDate.of(2026, 11, 20));
		assertThat(evaluations.get(1004L).sourceType()).isEqualTo(1);
		assertThat(evaluations.get(2001L).title()).isEqualTo("Évaluation SAE1.01");
		assertThat(evaluations.get(2001L).type()).isEqualTo(EvaluationType.AUTRE);
	}

	@Test
	void programmeWithoutPublishedBulletinHasModulesButNoEvaluations() throws IOException {
		SourceProgramme withoutBulletin = mapper.mapProgramme(handBuiltProgramme(), null);
		SourceProgramme unpublished = mapper.mapProgramme(handBuiltProgramme(), handBuiltBulletin(false, true));

		for (SourceProgramme programme : List.of(withoutBulletin, unpublished)) {
			assertThat(programme.modules()).hasSize(3);
			assertThat(programme.evaluations()).isEmpty();
			SourceModule r101 = programme.modules().getFirst();
			assertThat(r101.coefficientByUeCode().get("UE1.1")).isEqualByComparingTo("5");
		}
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 3 · Bulletin, moyennes et étudiant
	// ---------------------------------------------------------------------------------------------

	@Test
	void mapsOfficialSampleBulletinWithoutException() throws IOException {
		BulletinDto sample = sampleBulletin();

		SourceBulletin bulletin = mapper.mapBulletin(sample, LocalDate.of(2022, 8, 20));
		SourceProgramme programme = mapper.mapProgramme(sampleProgramme(sample), sample);

		assertThat(bulletin.published()).isTrue();
		// 21 évaluations, toutes sans date : notées (NOTE) ou pas encore (ATT)
		assertThat(bulletin.grades()).hasSize(21);
		Map<Long, SourceGrade> grades = byCode(bulletin.grades(), SourceGrade::evaluationExternalId);
		assertThat(grades.get(9L).status()).isEqualTo(GradeStatus.NOTE);
		assertThat(grades.get(9L).score()).isEqualByComparingTo("4.09");
		assertThat(grades.get(9L).maxScore()).isEqualByComparingTo("20");
		assertThat(grades.get(1L).status()).isEqualTo(GradeStatus.ATT);
		assertThat(bulletin.grades()).filteredOn(grade -> grade.status() == GradeStatus.NOTE).hasSize(7);

		SourceAverage semester = average(bulletin, AverageScope.SEMESTER, null, null);
		assertThat(semester.value()).isEqualByComparingTo("5.31");
		assertThat(semester.rank()).isEqualTo(10); // show_rangs = true
		SourceAverage ue = average(bulletin, AverageScope.UE, "RT1.1", null);
		assertThat(ue.value()).isEqualByComparingTo("3.73");
		assertThat(ue.rank()).isEqualTo(10); // show_ue_rangs = true
		assertThat(average(bulletin, AverageScope.MODULE_IN_UE, "RT1.1", "R108").value()).isEqualByComparingTo("3.04");
		assertThat(bulletin.averages()).filteredOn(average -> average.scope() == AverageScope.MODULE_IN_UE)
			.noneMatch(average -> average.moduleCode().equals("R101")); // « ~ »
		assertThat(bulletin.averages()).noneMatch(average -> average.scope() == AverageScope.MODULE); // moyenne {}

		// cohérence programme ↔ bulletin : chaque renvoi par code ou par id se résout
		assertThat(programme.evaluations()).hasSize(21);
		assertThat(programme.evaluations()).extracting(SourceEvaluation::externalId)
			.containsExactlyInAnyOrderElementsOf(grades.keySet());
		List<String> ueCodes = programme.ues().stream().map(SourceUe::code).toList();
		List<String> moduleCodes = programme.modules().stream().map(SourceModule::code).toList();
		assertThat(bulletin.averages()).allSatisfy(average -> {
			if (average.ueCode() != null) {
				assertThat(ueCodes).contains(average.ueCode());
			}
			if (average.moduleCode() != null) {
				assertThat(moduleCodes).contains(average.moduleCode());
			}
		});
		SourceModule r101 = byCode(programme.modules(), SourceModule::code).get("R101");
		assertThat(r101.coefficientByUeCode().get("RT1.1")).isEqualByComparingTo("12");
		assertThat(byCode(programme.evaluations(), SourceEvaluation::externalId).get(3L).weightByUeCode())
			.containsOnlyKeys("RT1.1", "RT2.1", "RT3.1");
	}

	@Test
	void promoAveragesAreNullWhenShowMoyPromoIsFalse() throws IOException {
		SourceBulletin sample = mapper.mapBulletin(sampleBulletin(), TODAY); // show_moypromo = false
		SourceBulletin hidden = mapper.mapBulletin(handBuiltBulletin(true, false), TODAY);

		assertThat(sample.averages()).isNotEmpty()
			.allSatisfy(average -> {
				assertThat(average.promoAvg()).isNull();
				assertThat(average.promoCount()).isNull();
			});
		assertThat(hidden.averages()).isNotEmpty()
			.allSatisfy(average -> {
				assertThat(average.promoAvg()).isNull();
				assertThat(average.promoCount()).isNull();
				assertThat(average.rank()).isNull();
			});
	}

	@Test
	void promoAveragesAndRanksAreKeptWhenPublished() throws IOException {
		SourceBulletin bulletin = mapper.mapBulletin(handBuiltBulletin(true, true), TODAY);

		SourceAverage semester = average(bulletin, AverageScope.SEMESTER, null, null);
		assertThat(semester.promoAvg()).isEqualByComparingTo("11.2");
		assertThat(semester.promoCount()).isEqualTo(108);
		assertThat(semester.rank()).isEqualTo(3); // « 3 ex »
		SourceAverage ue = average(bulletin, AverageScope.UE, "UE1.1", null);
		assertThat(ue.promoAvg()).isEqualByComparingTo("10.5");
		assertThat(ue.promoCount()).isEqualTo(107);
		assertThat(ue.rank()).isNull(); // show_ue_rangs = false
		SourceAverage module = average(bulletin, AverageScope.MODULE, null, "R1.01");
		assertThat(module.value()).isEqualByComparingTo("13.25");
		assertThat(module.promoAvg()).isEqualByComparingTo("12");
		assertThat(module.rank()).isEqualTo(12); // show_mod_rangs = true
		SourceAverage moduleInUe = average(bulletin, AverageScope.MODULE_IN_UE, "UE1.1", "R1.01");
		assertThat(moduleInUe.value()).isEqualByComparingTo("13.5");
		assertThat(moduleInUe.promoAvg()).isNull();
		// l'UE sport n'a pas de moyenne reprise
		assertThat(bulletin.averages()).noneMatch(average -> "UES".equals(average.ueCode()));
	}

	@Test
	void blockedGeneralAverageIsNotMapped() throws IOException {
		BulletinDto blocked = JSON.readValue("""
				{"publie": true, "options": {"block_moyenne_generale": true, "show_moypromo": true},
				 "semestre": {"notes": {"value": "12.00", "moy": "11.00"}}, "ues": {}, "ressources": {}, "saes": {}}
				""", BulletinDto.class);

		assertThat(mapper.mapBulletin(blocked, TODAY).averages()).isEmpty();
	}

	@Test
	void unpublishedBulletinGivesNothing() throws IOException {
		SourceBulletin bulletin = mapper.mapBulletin(handBuiltBulletin(false, true), TODAY);

		assertThat(bulletin).isEqualTo(new SourceBulletin(false, List.of(), List.of()));
	}

	@Test
	void handBuiltBulletinWithAbsExcAtt() throws IOException {
		SourceBulletin bulletin = mapper.mapBulletin(handBuiltBulletin(true, true), TODAY);

		Map<Long, SourceGrade> grades = byCode(bulletin.grades(), SourceGrade::evaluationExternalId);
		assertThat(grades.get(1001L)).isEqualTo(new SourceGrade(1001, GradeStatus.NOTE, new BigDecimal("14.50"),
				BigDecimal.valueOf(20)));
		assertThat(grades.get(1002L).status()).isEqualTo(GradeStatus.ABS);
		assertThat(grades.get(1002L).score()).isNull();
		assertThat(grades.get(1003L).status()).isEqualTo(GradeStatus.ABJ);
		assertThat(grades.get(1004L).status()).isEqualTo(GradeStatus.ATT);
		assertThat(grades.get(1005L).status()).isEqualTo(GradeStatus.ATT); // « ~ », évaluation à venir
		assertThat(grades).doesNotContainKey(1006L); // « ~ », évaluation passée : pas de ligne
		assertThat(grades.get(2001L).score()).isEqualByComparingTo("0"); // « 00.00 » : vraie note
		assertThat(grades.get(2001L).status()).isEqualTo(GradeStatus.NOTE);
	}

	@Test
	void mapsStudentWithNormalizedCase() {
		EtudiantDto etudiant = new EtudiantDto(77, " 22408751 ", " Camille.MARTIN@Etu.Example.org", "jean-pierre",
				"DE LA FONTAINE", null);

		SourceStudent student = mapper.mapStudent(etudiant, " S4 ");

		assertThat(student).isEqualTo(new SourceStudent(77, "22408751", "camille.martin@etu.example.org",
				"Jean-Pierre", "De La Fontaine", "S4"));
	}

	@ParameterizedTest
	@CsvSource({
			"MARTIN,          Martin",
			"camille,         Camille",
			"jean-pierre,     Jean-Pierre",
			"D'ALEMBERT,      D'Alembert",
			"ÉLODIE,          Élodie",
			"'  marie   anne ', Marie Anne",
	})
	void capitalizesNames(String raw, String expected) {
		assertThat(ScoDocMapper.capitalizeName(raw)).isEqualTo(expected);
	}

	@Test
	void studentWithoutEmailOrGroupGetsEmptyStringsButNipIsRequired() {
		SourceStudent student = mapper.mapStudent(new EtudiantDto(5, "N5", null, "A", "B"), null);
		assertThat(student.email()).isEmpty();
		assertThat(student.group()).isEmpty();

		assertThatThrownBy(() -> mapper.mapStudent(new EtudiantDto(6, " ", "a@b.c", "A", "B"), "S1"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining("a@b.c");
	}

	@Test
	void groupIsTheFirstNamedGroupOfANamedPartition() {
		EtudiantDto etudiant = new EtudiantDto(5, "N5", null, "A", "B", List.of(new GroupeDto(null, null),
				new GroupeDto("TD", " S4 "), new GroupeDto("TP", "S4A")));

		assertThat(mapper.groupOf(etudiant)).isEqualTo("S4");
		assertThat(mapper.groupOf(new EtudiantDto(5, "N5", null, "A", "B"))).isNull();
	}

	@Test
	void noFieldOutsideTheWhitelistLeavesTheMapper() throws IOException {
		BulletinDto sample = sampleBulletin(); // contient date de naissance, domicile, INE, civilité...
		SourceStudent student = mapper.mapStudent(sample.etudiant(), "G1");

		Map<String, Object> json = JSON.readValue(JSON.writeValueAsString(student), new TypeReference<>() {
		});

		assertThat(json.keySet()).containsExactlyInAnyOrder("externalId", "nip", "email", "firstName", "lastName",
				"group");
		assertThat(student).isEqualTo(new SourceStudent(1, "1", "sacha.gross@example.com", "Sacha", "Gross", "G1"));
	}

	@Test
	void parsesScoDocDatesAndRanks() {
		assertThat(ScoDocMapper.parseDate("2022-01-15")).isEqualTo(LocalDate.of(2022, 1, 15));
		assertThat(ScoDocMapper.parseDate("2026-01-15T08:00:00+01:00")).isEqualTo(LocalDate.of(2026, 1, 15));
		assertThat(ScoDocMapper.parseDate("15/01/2022")).isEqualTo(LocalDate.of(2022, 1, 15));
		assertThat(ScoDocMapper.parseDate("demain")).isNull();
		assertThat(ScoDocMapper.parseDate(null)).isNull();
		assertThat(ScoDocMapper.parseRank("10")).isEqualTo(10);
		assertThat(ScoDocMapper.parseRank("3 ex")).isEqualTo(3);
		assertThat(ScoDocMapper.parseRank("0")).isNull();
		assertThat(ScoDocMapper.parseRank("~")).isNull();
		assertThat(ScoDocMapper.parseDecimal("08.99")).contains(new BigDecimal("08.99"));
		assertThat(ScoDocMapper.parseDecimal("NaN")).isEmpty();
	}

	@Nested
	class MapperIsPure {

		@Test
		void toleratesMissingBlocks() throws IOException {
			BulletinDto minimal = JSON.readValue("{\"publie\": true}", BulletinDto.class);
			ProgrammeDto empty = JSON.readValue("{}", ProgrammeDto.class);

			assertThatCode(() -> mapper.mapBulletin(minimal, TODAY)).doesNotThrowAnyException();
			assertThat(mapper.mapBulletin(minimal, TODAY).grades()).isEmpty();
			assertThat(mapper.mapProgramme(empty, minimal).ues()).isEmpty();
		}

	}

	// ---------------------------------------------------------------------------------------------
	// Jeux de données
	// ---------------------------------------------------------------------------------------------

	private static BulletinDto sampleBulletin() throws IOException {
		try (InputStream json = new ClassPathResource("scodoc/sample_bulletin.json").getInputStream()) {
			return JSON.readValue(json, BulletinDto.class);
		}
	}

	/** Programme cohérent avec le bulletin officiel : mêmes ids de moduleimpl et d'UE, coefficients à lire. */
	private static ProgrammeDto sampleProgramme(BulletinDto sample) throws IOException {
		StringBuilder json = new StringBuilder("{\"ues\": [");
		json.append(sample.ues()
			.entrySet()
			.stream()
			.map(ue -> "{\"id\": %d, \"acronyme\": \"%s\", \"titre\": \"UE\", \"type\": 0}".formatted(ue.getValue().id(),
					ue.getKey()))
			.collect(Collectors.joining(",")));
		json.append("], \"ressources\": [");
		json.append(moduleImpls(sample.ressources().entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue().id()))
			.toList(), 2));
		json.append("], \"saes\": [");
		json.append(moduleImpls(sample.saes().entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue().id()))
			.toList(), 3));
		json.append("]}");
		return JSON.readValue(json.toString(), ProgrammeDto.class);
	}

	private static String moduleImpls(List<Map.Entry<String, Long>> codes, int moduleType) {
		return codes.stream()
			.map(entry -> """
					{"id": %d, "module_id": %d, "module": {"id": %d, "code": "%s", "titre": "Module %s",
					 "module_type": %d, "ue_coefs": []}}
					""".formatted(entry.getValue(), entry.getValue(), entry.getValue(), entry.getKey(), entry.getKey(),
					moduleType))
			.collect(Collectors.joining(","));
	}

	private static ProgrammeDto handBuiltProgramme() throws IOException {
		return JSON.readValue("""
				{"ues": [
				   {"id": 11, "acronyme": "UE1.1", "titre": "Réaliser", "numero": 1, "type": 0, "ects": 10},
				   {"id": 12, "acronyme": "UE1.2", "titre": "Optimiser", "numero": 2, "type": 0, "ects": 8},
				   {"id": 19, "acronyme": "UES", "titre": "Sport et culture", "numero": 9, "type": 1}],
				 "ressources": [
				   {"id": 101, "module_id": 501, "module": {"id": 501, "code": "R1.01", "titre": "Initiation au dév.",
				    "module_type": 2, "ue_coefs": [{"ue_id": 11, "coef": 5}, {"ue_id": 12, "coef": 2},
				                                   {"ue_id": 19, "coef": 1}]}},
				   {"id": 102, "module_id": 502, "module": {"id": 502, "code": "R1.02", "titre": "Web",
				    "module_type": 2, "ue_coefs": [{"ue_id": 11, "coef": 4}, {"ue_id": 12, "coef": 0}]}}],
				 "saes": [
				   {"id": 201, "module_id": 601, "module": {"id": 601, "code": "SAE1.01", "titre": "Implémentation",
				    "module_type": 3, "ue_coefs": [{"ue_id": 11, "coef": 20}]}}]}
				""", ProgrammeDto.class);
	}

	/**
	 * Bulletin construit à la main : une évaluation par statut ScoDoc (« 14.50 », « ABS », « EXC », « ATT », « ~ » à
	 * venir, « ~ » passée, « 00.00 »), des moyennes à tous les niveaux et une UE sport.
	 */
	private static BulletinDto handBuiltBulletin(boolean published, boolean showPromo) throws IOException {
		return JSON.readValue("""
				{"publie": %s,
				 "etudiant": {"id": 77, "code_nip": "N77", "email": "x@example.org", "prenom": "X", "nom": "Y",
				              "date_naissance": "01/01/2005"},
				 "options": {"show_moypromo": %s, "show_rangs": %s, "show_ue_rangs": false, "show_mod_rangs": %s},
				 "semestre": {"notes": {"value": "12.37", "moy": "11.20", "min": "02.00", "max": "18.00"},
				              "rang": {"value": "3 ex", "total": 108}},
				 "ues": {
				   "UE1.1": {"id": 11, "type": 0,
				             "moyenne": {"value": "13.10", "moy": "10.50", "rang": "4", "total": 107},
				             "ressources": {"R1.01": {"id": 101, "coef": 6.0, "moyenne": "13.50"},
				                            "R1.02": {"id": 102, "coef": 4.0, "moyenne": "~"}},
				             "saes": {"SAE1.01": {"id": 201, "coef": 20.0, "moyenne": "00.00"}}},
				   "UE1.2": {"id": 12, "type": 0, "moyenne": {"value": "~"},
				             "ressources": {"R1.01": {"id": 101, "coef": 2.0, "moyenne": "11.00"}}, "saes": {}},
				   "UES": {"id": 19, "type": 1, "moyenne": {"value": "15.00"}, "ressources": {}, "saes": {}}},
				 "ressources": {
				   "R1.01": {"id": 101, "titre": "Initiation au dév.",
				             "moyenne": {"value": "13.25", "moy": "12.00", "rang": "12", "total": 108},
				             "evaluations": [
				     {"id": 1001, "description": "DS1 structures de contrôle", "coef": "02.00", "evaluation_type": 0,
				      "date": "2026-10-15", "note": {"value": "14.50"}, "poids": {"UE1.1": 1.5, "UE1.2": 0.0}},
				     {"id": 1002, "description": "TP noté", "coef": "01.00", "evaluation_type": 0,
				      "date": "2026-11-20T08:00:00+01:00", "note": {"value": "ABS"}, "poids": {"UE1.1": 1, "UE1.2": 1}},
				     {"id": 1003, "description": "Projet", "coef": "01.00", "evaluation_type": 0,
				      "date": "2026-11-21", "note": {"value": "EXC"}, "poids": {"UE1.1": 1, "UE1.2": 1, "UES": 1}},
				     {"id": 1004, "description": "Rattrapage DS1", "coef": "02.00", "evaluation_type": 1,
				      "date": "2026-11-22", "note": {"value": "ATT"}, "poids": {"UE1.1": 1, "UE1.2": 1}}]},
				   "R1.02": {"id": 102, "titre": "Web", "moyenne": {},
				             "evaluations": [
				     {"id": 1005, "description": "Soutenance", "coef": "01.00", "evaluation_type": 0,
				      "date": "2027-01-10", "note": {"value": "~"}, "poids": {"UE1.1": 1}},
				     {"id": 1006, "description": "TP1", "coef": "01.00", "evaluation_type": 0,
				      "date": "2026-10-01", "note": {"value": "~"}, "poids": {"UE1.1": 1}}]}},
				 "saes": {
				   "SAE1.01": {"id": 201, "titre": "Implémentation", "moyenne": null,
				               "evaluations": [
				     {"id": 2001, "description": "", "coef": "01.00", "evaluation_type": 0,
				      "date": null, "note": {"value": "00.00"}, "poids": {"UE1.1": 1}}]}}}
				""".formatted(published, showPromo, showPromo, showPromo), BulletinDto.class);
	}

	private static SourceAverage average(SourceBulletin bulletin, AverageScope scope, String ueCode, String moduleCode) {
		return bulletin.averages()
			.stream()
			.filter(average -> average.scope() == scope)
			.filter(average -> Objects.equals(average.ueCode(), ueCode))
			.filter(average -> Objects.equals(average.moduleCode(), moduleCode))
			.findFirst()
			.orElseThrow(() -> new AssertionError("Pas de moyenne " + scope + " " + ueCode + " " + moduleCode));
	}

	private static <K, V> Map<K, V> byCode(List<V> values, Function<V, K> key) {
		return values.stream().collect(Collectors.toMap(key, Function.identity()));
	}

	private static Logger mapperLogger() {
		return (Logger) LoggerFactory.getLogger(ScoDocMapper.class);
	}

}
