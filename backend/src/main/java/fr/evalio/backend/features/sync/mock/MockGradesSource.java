package fr.evalio.backend.features.sync.mock;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import fr.evalio.backend.features.sync.GradesSource;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Source de notes factice pour le développement et les tests, sans accès à ScoDoc.
 *
 * <p>Les données (celles des maquettes, {@code frontend/src/api/mock/data.ts}, plus deux étudiants fictifs) sont lues
 * dans {@value #DATA_FILE}. Le bean n'existe que si {@code evalio.grades-source=mock}, et refuse de démarrer en profil
 * {@code prod} : mieux vaut un démarrage en échec qu'une prod qui sert de fausses notes.
 */
@Component
@ConditionalOnProperty(name = "evalio.grades-source", havingValue = "mock")
public class MockGradesSource implements GradesSource {

	static final String DATA_FILE = "mock/grades-source.json";

	private static final Logger log = LoggerFactory.getLogger(MockGradesSource.class);

	private static final JsonMapper JSON = JsonMapper.builder()
		.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
		.build();

	private final MockDataset dataset;

	public MockGradesSource(Environment environment) {
		if (environment.matchesProfiles("prod")) {
			throw new IllegalStateException(
					"evalio.grades-source=mock est interdit en profil prod : la prod ne doit jamais servir de fausses notes");
		}
		this.dataset = load();
		log.warn("Source de notes MOCK active ({}) : données factices, aucun appel à ScoDoc", DATA_FILE);
	}

	@Override
	public List<SourceSemester> currentSemesters() {
		return dataset.semesters().stream().map(MockSemester::semester).toList();
	}

	@Override
	public SourceProgramme programme(SourceSemester semester) {
		return find(semester).programme();
	}

	@Override
	public List<SourceStudent> students(SourceSemester semester) {
		Map<Long, SourceBulletin> bulletins = find(semester).bulletins();
		return dataset.students().stream().filter(student -> bulletins.containsKey(student.externalId())).toList();
	}

	@Override
	public SourceBulletin bulletin(SourceSemester semester, SourceStudent student) {
		SourceBulletin bulletin = find(semester).bulletins().get(student.externalId());
		if (bulletin == null) {
			throw new IllegalArgumentException(student + " n'est pas inscrit au semestre " + semester.code());
		}
		return bulletin;
	}

	private MockSemester find(SourceSemester semester) {
		return dataset.semesters()
			.stream()
			.filter(candidate -> candidate.semester().externalId() == semester.externalId())
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Semestre inconnu du mock : " + semester.externalId()));
	}

	private static MockDataset load() {
		try (InputStream in = new ClassPathResource(DATA_FILE).getInputStream()) {
			return JSON.readValue(in, MockDataset.class);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Impossible de lire " + DATA_FILE, e);
		}
	}

	/**
	 * Contenu de {@value #DATA_FILE} : les étudiants, puis pour chaque semestre son programme et ses bulletins.
	 *
	 * @param notice avertissement lisible dans le fichier (données fictives), ignoré par le code
	 */
	record MockDataset(String notice, List<SourceStudent> students, List<MockSemester> semesters) {

		MockDataset {
			students = List.copyOf(students);
			semesters = List.copyOf(semesters);
		}

	}

	/**
	 * Un semestre du mock.
	 *
	 * @param bulletins bulletin de chaque étudiant inscrit, indexé par {@link SourceStudent#externalId()}
	 */
	record MockSemester(SourceSemester semester, SourceProgramme programme, Map<Long, SourceBulletin> bulletins) {

		MockSemester {
			Objects.requireNonNull(semester, "semester");
			Objects.requireNonNull(programme, "programme");
			bulletins = Map.copyOf(bulletins);
		}

	}

}
