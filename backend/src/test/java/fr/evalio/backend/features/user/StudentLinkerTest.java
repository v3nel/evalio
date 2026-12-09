package fr.evalio.backend.features.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.grades.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Règles de rapprochement CAS → étudiant, sans Spring ni base. */
@ExtendWith(MockitoExtension.class)
class StudentLinkerTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T09:00:00Z"), ZoneId.of("Europe/Paris"));

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

	private static final String DEPT = "INFO";

	private static final UUID CAMILLE = UUID.randomUUID();

	private static final UUID HOMONYME = UUID.randomUUID();

	@Mock
	private StudentRepository students;

	private StudentLinker linker;

	@BeforeEach
	void setUp() {
		EvalioProperties props = mock(EvalioProperties.class);
		EvalioProperties.Scodoc scodoc = new EvalioProperties.Scodoc("http://scodoc", DEPT, "", "",
				Duration.ofSeconds(5), Duration.ofSeconds(30));
		when(props.scodoc()).thenReturn(scodoc);
		linker = new StudentLinker(students, props, CLOCK);
	}

	@Test
	void linksByNip() {
		when(students.findLinkableIdsByNip("22408751", DEPT, TODAY)).thenReturn(List.of(CAMILLE));

		assertThat(linker.findStudentId("22408751", "camille.martin@etu.umontpellier.fr")).contains(CAMILLE);
		assertThat(linker.match(" 22408751 ", null)).hasValueSatisfying(m -> {
			assertThat(m.studentId()).isEqualTo(CAMILLE);
			assertThat(m.key()).isEqualTo(StudentLinker.LinkKey.NIP);
		});
		verify(students, never()).findLinkableIdsByEmail(anyString(), anyString(), any());
	}

	@Test
	void fallsBackToEmail() {
		when(students.findLinkableIdsByEmail("Camille.Martin@etu.umontpellier.fr", DEPT, TODAY))
			.thenReturn(List.of(CAMILLE));

		assertThat(linker.match(null, "Camille.Martin@etu.umontpellier.fr")).hasValueSatisfying(m -> {
			assertThat(m.studentId()).isEqualTo(CAMILLE);
			assertThat(m.key()).isEqualTo(StudentLinker.LinkKey.EMAIL);
		});
		assertThat(linker.findStudentId("  ", "Camille.Martin@etu.umontpellier.fr")).contains(CAMILLE);
	}

	@Test
	void ambiguousEmailGivesNoLink() {
		when(students.findLinkableIdsByEmail("partage@etu.umontpellier.fr", DEPT, TODAY))
			.thenReturn(List.of(CAMILLE, HOMONYME));

		assertThat(linker.findStudentId(null, "partage@etu.umontpellier.fr")).isEmpty();
	}

	@Test
	void ambiguousNipGivesNoLink() {
		when(students.findLinkableIdsByNip("22408751", DEPT, TODAY)).thenReturn(List.of(CAMILLE, HOMONYME));

		assertThat(linker.findStudentId("22408751", null)).isEmpty();
	}

	@Test
	void unknownGivesNoLink() {
		when(students.findLinkableIdsByNip("00000000", DEPT, TODAY)).thenReturn(List.of());

		assertThat(linker.findStudentId("00000000", null)).isEmpty();
		assertThat(linker.findStudentId(null, null)).isEmpty();
		assertThat(linker.findStudentId("", " ")).isEmpty();
	}

	@Test
	void unknownNipNeverFallsBackToEmail() {
		// Le CAS fournit un NIP inconnu (étudiant pas encore synchronisé, ou NIP qui contredit la fiche) : l'e-mail
		// ne doit pas servir de « deuxième chance ».
		when(students.findLinkableIdsByNip("11111111", DEPT, TODAY)).thenReturn(List.of());

		assertThat(linker.findStudentId("11111111", "camille.martin@etu.umontpellier.fr")).isEmpty();
		verify(students, never()).findLinkableIdsByEmail(anyString(), anyString(), any());
	}

}
