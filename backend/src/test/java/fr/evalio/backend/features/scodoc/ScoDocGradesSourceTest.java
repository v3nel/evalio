package fr.evalio.backend.features.scodoc;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import fr.evalio.backend.features.scodoc.dto.GroupeDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeDto;
import fr.evalio.backend.features.sync.GradesSource;
import fr.evalio.backend.features.sync.mock.MockGradesSource;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScoDocGradesSourceTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneId.of("Europe/Paris"));

	private static final SourceSemester S1 = new SourceSemester(1, "S1", "Semestre 1", "2026-2027",
			LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31), "INFO");

	private final ScoDocClient client = mock(ScoDocClient.class);

	private final ScoDocGradesSource source = new ScoDocGradesSource(client, new ScoDocMapper(), CLOCK,
			properties("INFO"));

	@BeforeEach
	void stubStudents() {
		when(client.etudiants(1)).thenReturn(List.of(
				new EtudiantDto(5, "NIP5", null, "ALEX", "DUPONT", List.of(new GroupeDto("TD", "S4"))),
				new EtudiantDto(6, "NIP6", null, "sam", "durand", List.of()),
				new EtudiantDto(7, null, null, "SANS", "NIP", List.of())));
		when(client.bulletin(5, 1)).thenReturn(bulletin(5, true, "Alex.Dupont@Example.org"));
		when(client.bulletin(6, 1)).thenReturn(bulletin(6, true, "sam.durand@example.org"));
	}

	@Test
	void currentSemestersSkipsInvalidFormsemestres() {
		when(client.formsemestresCourants()).thenReturn(List.of(formsemestre(1, "2026-09-01"),
				formsemestre(2, null)));

		assertThat(source.currentSemesters()).containsExactly(S1);
	}

	@Test
	void programmeReadsEvaluationsFromFirstPublishedBulletin() {
		when(client.bulletin(5, 1)).thenReturn(bulletin(5, false, "a@example.org"));
		when(client.programme(1)).thenReturn(programme());

		SourceProgramme programme = source.programme(S1);

		assertThat(programme.modules()).singleElement().satisfies(module -> {
			assertThat(module.code()).isEqualTo("R1.01");
			assertThat(module.coefficientByUeCode().get("UE1.1")).isEqualByComparingTo("6");
		});
		assertThat(programme.evaluations()).singleElement()
			.satisfies(evaluation -> assertThat(evaluation.externalId()).isEqualTo(1001));
		verify(client).bulletin(5, 1);
		verify(client).bulletin(6, 1);
	}

	@Test
	void studentsTakeEmailFromBulletinAndBulletinsAreFetchedOnce() {
		List<SourceStudent> students = source.students(S1);

		assertThat(students).containsExactly(
				new SourceStudent(5, "NIP5", "alex.dupont@example.org", "Alex", "Dupont", "S4"),
				new SourceStudent(6, "NIP6", "sam.durand@example.org", "Sam", "Durand", ""));
		assertThat(source.prefetchedCount()).isEqualTo(2);

		SourceBulletin bulletin = source.bulletin(S1, students.getFirst());
		source.bulletin(S1, students.getFirst());

		assertThat(bulletin.grades()).singleElement()
			.satisfies(grade -> assertThat(grade.status()).isEqualTo(GradeStatus.NOTE));
		verify(client, times(2)).bulletin(5, 1); // une fois via students(), une fois après consommation du cache
		verify(client).bulletin(6, 1);
		verify(client, never()).bulletin(7, 1);
		assertThat(source.prefetchedCount()).isEqualTo(1);
	}

	@Test
	void studentWithoutBulletinIsSkippedButSystemicErrorsPropagate() {
		when(client.bulletin(6, 1)).thenThrow(new ScoDocNotFoundException("Ressource ScoDoc introuvable"));

		assertThat(source.students(S1)).extracting(SourceStudent::externalId).containsExactly(5L);

		when(client.bulletin(anyLong(), anyLong())).thenThrow(new ScoDocPermissionException("Accès refusé"));
		source.currentSemesters(); // vide le cache
		assertThatThrownBy(() -> source.students(S1)).isInstanceOf(ScoDocPermissionException.class);
	}

	@Test
	void scodocSourceIsSelectedOnlyWhenPropertyIsScodoc() {
		ApplicationContextRunner runner = new ApplicationContextRunner()
			.withBean(ScoDocClient.class, () -> client)
			.withBean(ScoDocMapper.class)
			.withBean(Clock.class, () -> CLOCK)
			.withBean(EvalioProperties.class, () -> properties("INFO"))
			.withUserConfiguration(MockGradesSource.class, ScoDocGradesSource.class);

		runner.withPropertyValues("evalio.grades-source=scodoc")
			.withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("prod"))
			.run(ctx -> {
				assertThat(ctx).hasNotFailed();
				assertThat(ctx).getBean(GradesSource.class).isInstanceOf(ScoDocGradesSource.class);
			});
		runner.withPropertyValues("evalio.grades-source=mock")
			.run(ctx -> assertThat(ctx).getBean(GradesSource.class).isInstanceOf(MockGradesSource.class));
	}

	private static EvalioProperties properties(String dept) {
		return new EvalioProperties(
				new EvalioProperties.Cas(false, "http://cas", "http://service", "test-key", Duration.ofSeconds(5),
						new EvalioProperties.Cas.Attributes("supannEtuId", "mail")),
				new EvalioProperties.Scodoc("http://scodoc", dept, "", "", Duration.ofSeconds(5), Duration.ofSeconds(30)),
				new EvalioProperties.Privacy(5),
				new EvalioProperties.Sync(false, "0 0 4 * * *"),
				new EvalioProperties.Retention(8, 20, 365),
				new EvalioProperties.Security(List.of()),
				new EvalioProperties.Institution("IUT Montpellier-Sète", "BUT Informatique"));
	}

	private static FormSemestreDto formsemestre(long id, String start) {
		String dates = (start == null) ? "" : ", \"date_debut_iso\": \"%s\", \"date_fin_iso\": \"2027-01-31\"".formatted(start);
		return JSON.readValue("""
				{"id": %d, "semestre_id": 1, "annee_scolaire": 2026, "etat": true%s}
				""".formatted(id, dates), FormSemestreDto.class);
	}

	private static ProgrammeDto programme() {
		return JSON.readValue("""
				{"ues": [{"id": 11, "acronyme": "UE1.1", "titre": "Réaliser", "type": 0}],
				 "ressources": [{"id": 101, "module_id": 501, "module": {"id": 501, "code": "R1.01", "titre": "Init",
				   "module_type": 2, "ue_coefs": [{"ue_id": 11, "coef": 5}]}}],
				 "saes": []}
				""", ProgrammeDto.class);
	}

	private static BulletinDto bulletin(long etudid, boolean published, String email) {
		return JSON.readValue("""
				{"publie": %s,
				 "etudiant": {"id": %d, "code_nip": "NIP%d", "email": "%s", "prenom": "X", "nom": "Y"},
				 "options": {},
				 "ues": {"UE1.1": {"id": 11, "type": 0, "moyenne": {"value": "~"},
				                   "ressources": {"R1.01": {"id": 101, "coef": 6.0, "moyenne": "~"}}, "saes": {}}},
				 "ressources": {"R1.01": {"id": 101, "titre": "Init", "evaluations": [
				   {"id": 1001, "description": "DS1", "coef": "01.00", "evaluation_type": 0, "date": "2026-10-01",
				    "note": {"value": "12.00"}, "poids": {"UE1.1": 1}}]}},
				 "saes": {}}
				""".formatted(published, etudid, etudid, email), BulletinDto.class);
	}

}
