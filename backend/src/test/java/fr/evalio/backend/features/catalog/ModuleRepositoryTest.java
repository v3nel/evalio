package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.features.grades.Enrollment;
import fr.evalio.backend.features.grades.EnrollmentId;
import fr.evalio.backend.features.grades.EnrollmentState;
import fr.evalio.backend.features.grades.Grade;
import fr.evalio.backend.features.grades.GradeId;
import fr.evalio.backend.features.grades.GradeRepository;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.grades.OfficialAverage;
import fr.evalio.backend.features.grades.OfficialAverageRepository;
import fr.evalio.backend.features.grades.AverageScope;
import fr.evalio.backend.features.grades.PromoStats;
import fr.evalio.backend.features.grades.Student;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import fr.evalio.backend.features.user.Role;
import fr.evalio.backend.features.user.Theme;
import fr.evalio.backend.features.user.UserSettings;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Isolation A/B au niveau repository : un étudiant ne voit que les semestres, UE, modules et notes des semestres
 * auxquels il est inscrit.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class ModuleRepositoryTest {

	@Autowired
	private ModuleRepository modules;

	@Autowired
	private SemesterRepository semesters;

	@Autowired
	private UeRepository ues;

	@Autowired
	private GradeRepository grades;

	@Autowired
	private StudentRepository students;

	@Autowired
	private OfficialAverageRepository averages;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private TestEntityManager em;

	private AcademicYear year;

	private Semester s1;

	private Semester s2;

	private Module moduleS1;

	private Module moduleS2;

	private Ue ueS2;

	private Student a;

	private Student b;

	@BeforeEach
	void setUp() {
		year = em.persist(new AcademicYear("2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31),
				LocalDate.of(2027, 8, 20)));
		s1 = em.persist(new Semester(101, year, "S1", "Semestre 1", LocalDate.of(2026, 9, 1),
				LocalDate.of(2027, 1, 15), "INFO"));
		s2 = em.persist(new Semester(102, year, "S3", "Semestre 3", LocalDate.of(2026, 9, 1),
				LocalDate.of(2027, 1, 15), "INFO"));
		moduleS1 = em.persist(new Module(s1, 201, "R1.01", "Initiation au développement", ModuleKind.RESSOURCE, 1));
		moduleS2 = em.persist(new Module(s2, 202, "R3.01", "Développement web", ModuleKind.RESSOURCE, 1));
		ueS2 = em.persist(new Ue(s2, 301, "UE3.1", "Réaliser", new BigDecimal("5.0"), 1));
		a = em.persist(new Student(1, "NIP-A", "a@etu.example", "A", "Alpha", year, Instant.now()));
		b = em.persist(new Student(2, "NIP-B", "b@etu.example", "B", "Bravo", year, Instant.now()));
		em.persist(new Enrollment(new EnrollmentId(a.getId(), s1.getId()), "G1", EnrollmentState.I));
		em.persist(new Enrollment(new EnrollmentId(b.getId(), s2.getId()), "G2", EnrollmentState.I));
		em.flush();
	}

	@Test
	void studentCannotSeeModuleOfSemesterHeIsNotEnrolledIn() {
		assertThat(modules.findModuleForStudent(moduleS2.getId(), a.getId())).isEmpty();
		assertThat(modules.findModuleForStudent(moduleS2.getId(), b.getId())).isPresent();
	}

	@Test
	void moduleListOfAnotherSemesterIsEmpty() {
		assertThat(modules.findBySemesterForStudent(s2.getId(), a.getId())).isEmpty();
		assertThat(modules.findBySemesterForStudent(s2.getId(), b.getId())).extracting(Module::getCode)
			.containsExactly("R3.01");
	}

	@Test
	void semestersAndUesAreFilteredByEnrollment() {
		assertThat(semesters.findForStudent(a.getId())).extracting(Semester::getCode).containsExactly("S1");
		assertThat(semesters.findSemesterForStudent(s2.getId(), a.getId())).isEmpty();
		assertThat(ues.findUeForStudent(ueS2.getId(), a.getId())).isEmpty();
		assertThat(ues.findUeForStudent(ueS2.getId(), b.getId())).isPresent();
	}

	@Test
	void gradesOfAnotherStudentAreNeverReturned() {
		Evaluation ds = em.persist(new Evaluation(401, moduleS2, "DS1", EvaluationType.DS, 0,
				LocalDate.of(2026, 10, 10), BigDecimal.ONE));
		em.persist(new Grade(new GradeId(b.getId(), ds.getId()), GradeStatus.NOTE, new BigDecimal("14.50"),
				new BigDecimal("20"), Instant.now()));
		em.flush();

		assertThat(grades.findByStudentAndModule(a.getId(), moduleS2.getId())).isEmpty();
		assertThat(grades.findByStudentAndModule(b.getId(), moduleS2.getId())).singleElement()
			.satisfies(g -> assertThat(g.getScore()).isEqualByComparingTo("14.5"));
	}

	@Test
	void gradesAreLoadedWithTheirEvaluationInOneQuery() {
		for (int i = 0; i < 5; i++) {
			Evaluation ev = em.persist(new Evaluation(500 + i, moduleS2, "TP" + i, EvaluationType.TP, 0, null,
					BigDecimal.ONE));
			em.persist(new Grade(new GradeId(b.getId(), ev.getId()), GradeStatus.NOTE, BigDecimal.TEN,
					new BigDecimal("20"), Instant.now()));
		}
		em.flush();
		em.clear();
		Statistics stats = em.getEntityManager().getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
		stats.clear();

		List<Grade> result = grades.findByStudentAndModule(b.getId(), moduleS2.getId());
		result.forEach(g -> assertThat(g.getEvaluation().getTitle()).startsWith("TP"));

		assertThat(result).hasSize(5);
		assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
	}

	@Test
	void upsertIsIdempotent() {
		students.upsert(3, "NIP-C", "c@etu.example", "C", "Charlie", year.getId());
		students.upsert(3, "NIP-C", "c@etu.example", "C", "Charlie", year.getId());

		assertThat(students.findAll()).filteredOn(s -> s.getScodocEtudid() == 3).hasSize(1);
	}

	@Test
	void upsertUpdatesIdentityButKeepsTheSameRow() {
		students.upsert(3, "NIP-C", "c@etu.example", "C", "Charlie", year.getId());
		var id = students.findByScodocEtudid(3).orElseThrow().getId();

		students.upsert(3, "NIP-C", "new@etu.example", "C", "Charlie", year.getId());

		Student updated = students.findByScodocEtudid(3).orElseThrow();
		assertThat(updated.getId()).isEqualTo(id);
		assertThat(updated.getEmail()).isEqualTo("new@etu.example");
	}

	@Test
	void promoStatsAggregateOfficialModuleAverages() {
		em.persist(new OfficialAverage(a, s2, AverageScope.MODULE, null, moduleS2, new BigDecimal("10"),
				new BigDecimal("12"), 2, 2));
		em.persist(new OfficialAverage(b, s2, AverageScope.MODULE, null, moduleS2, new BigDecimal("14"),
				new BigDecimal("12"), 2, 1));
		em.flush();

		PromoStats stats = averages.promoStatsForModule(s2.getId(), moduleS2.getId());

		assertThat(stats.count()).isEqualTo(2);
		assertThat(stats.average()).isEqualByComparingTo("12");
	}

	@Test
	void appUserAndSettingsRoundTrip() {
		AppUser user = users.save(new AppUser("e1234567", a.getId(), Role.STUDENT, Instant.now()));
		UserSettings settings = new UserSettings(user.getId());
		settings.setTheme(Theme.DARK);
		em.persist(settings);
		em.flush();
		em.clear();

		assertThat(users.findByCasUid("e1234567")).hasValueSatisfying(u -> {
			assertThat(u.getStudentId()).isEqualTo(a.getId());
			assertThat(u.getPreviousLoginAt()).isNull();
		});
		assertThat(em.find(UserSettings.class, user.getId()).getTheme()).isEqualTo(Theme.DARK);
	}

}
