package fr.evalio.backend.features.catalog;

import java.time.LocalDate;
import java.util.UUID;

import fr.evalio.backend.support.AbstractMeIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/me/semesters} de bout en bout (vraie base, vraie sécurité, horloge figée au 2026-11-15 par
 * {@link AbstractMeIT}).
 */
class MeSemestersIT extends AbstractMeIT {

	private static final String PATH = "/api/me/semesters";

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Test
	void returnsOnlyEnrolledSemestersSortedByDate() throws Exception {
		// A : S1 puis S2 (insérés dans l'ordre inverse). Ni S3 (réservé à B) ni S5 (personne).
		mockMvc.perform(get(PATH).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id").value(contains(semesterShared.toString(), semesterOnlyA.toString())))
			.andExpect(jsonPath("$[*].code").value(contains("S1", "S2")));

		// B : S1 (partagé avec A) et S3 ; jamais S2. S1 et S3 ont la même date de début : leur ordre relatif (départagé
		// par l'uuid, aléatoire) n'est pas garanti, d'où containsInAnyOrder.
		mockMvc.perform(get(PATH).with(asStudent(b)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id")
				.value(containsInAnyOrder(semesterShared.toString(), semesterOnlyB.toString())));
	}

	@Test
	void jsonMatchesSemesterOfTypesTs() throws Exception {
		mockMvc.perform(get(PATH).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0]", aMapWithSize(7)))
			.andExpect(jsonPath("$[0].id").value(semesterShared.toString()))
			.andExpect(jsonPath("$[0].code").value("S1"))
			.andExpect(jsonPath("$[0].label").value("Semestre 1"))
			.andExpect(jsonPath("$[0].academicYear").value("2026-2027"))
			.andExpect(jsonPath("$[0].startDate").value("2026-09-01"))
			.andExpect(jsonPath("$[0].endDate").value("2027-01-31"))
			.andExpect(jsonPath("$[0].isCurrent").value(true))
			// Le nom est bien « isCurrent », pas « current » (accesseur isCurrent() du record).
			.andExpect(jsonPath("$[0]", not(hasKey("current"))));
	}

	@Test
	void emptyListWhenNoEnrollment() throws Exception {
		mockMvc.perform(get(PATH).with(asStudent(c)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").isArray())
			.andExpect(jsonPath("$", empty()));
	}

	@Test
	void isCurrentUsesClock() throws Exception {
		// Horloge figée au 2026-11-15 : S1 (2026-09-01 au 2027-01-31) est en cours, S2 (février 2027) ne l'est pas.
		mockMvc.perform(get(PATH).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].code").value("S1"))
			.andExpect(jsonPath("$[0].isCurrent").value(true))
			.andExpect(jsonPath("$[1].code").value("S2"))
			.andExpect(jsonPath("$[1].isCurrent").value(false));
	}

	@Test
	void isCurrentIsTrueForAtMostOneSemesterWhenSeveralContainToday() throws Exception {
		// Chevauchement : un second semestre commence plus tard mais contient aussi aujourd'hui -> le plus récent seul.
		var overlapping = insertSemester(year, "S1bis", "Semestre 1 bis", TODAY.minusDays(1), TODAY.plusDays(30));
		enroll(a, overlapping, "G1");

		mockMvc.perform(get(PATH).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.isCurrent == true)].code").value(contains("S1bis")));
	}

	@Test
	void noSemesterIsCurrentOutsideAnySemester() throws Exception {
		// C : un semestre déjà terminé, aucun en cours -> liste non vide, aucun isCurrent (contrairement à /api/me).
		var past = insertSemester(year, "S0", "Semestre 0", TODAY.minusDays(200), TODAY.minusDays(100));
		enroll(c, past, "G1");

		mockMvc.perform(get(PATH).with(asStudent(c)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].code").value("S0"))
			.andExpect(jsonPath("$[0].isCurrent").value(false));
	}

	@Test
	void withdrawnStudentStillSeesHisSemester() throws Exception {
		// Une inscription D (démission) reste une inscription : le semestre apparaît (l'historique reste consultable).
		enroll(c, semesterNobody, "G9", "D");

		mockMvc.perform(get(PATH).with(asStudent(c)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id").value(contains(semesterNobody.toString())));
	}

	@Test
	void academicYearsAreFetchedWithoutNPlusOne() throws Exception {
		// Un semestre dans une autre année : sans join fetch, chaque année distincte coûterait une requête de plus.
		UUID otherYear = insertAcademicYear("2025-2026", LocalDate.of(2025, 9, 1), LocalDate.of(2026, 8, 31));
		UUID past = insertSemester(otherYear, "S0", "Semestre 0", LocalDate.of(2025, 9, 1), LocalDate.of(2026, 1, 31));
		enroll(a, past, "G1");
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();

		mockMvc.perform(get(PATH).with(asStudent(a)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].academicYear").value(contains("2025-2026", "2026-2027", "2026-2027")));

		// 1 lecture du compte (AccountStillValidFilter) + 1 requête des semestres avec leur année.
		assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(2);
	}

	@Test
	void anonymousGets401() throws Exception {
		mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
	}

	@Test
	void accountWithoutStudentGets403() throws Exception {
		mockMvc.perform(get(PATH).with(asStudent(unlinked)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("STUDENT_NOT_FOUND"));
	}

}
