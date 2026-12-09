package fr.evalio.backend.features.scodoc;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import fr.evalio.backend.features.sync.GradesSource;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Source de notes de production : l'API ScoDoc ({@link ScoDocClient}) traduite par {@link ScoDocMapper}.
 *
 * <p>Particularités par rapport à « un appel client + un appel mapper » :
 * <ul>
 * <li>le programme ScoDoc ne contient pas les évaluations : {@link #programme} les lit dans le premier bulletin
 * publié du semestre (au plus {@value #MAX_BULLETINS_FOR_PROGRAMME} essais) ;</li>
 * <li>la liste des inscrits ne contient pas l'email : {@link #students} le lit dans le bulletin de chaque étudiant.
 * Pour ne pas télécharger chaque bulletin deux fois, les bulletins lus par {@link #programme} et {@link #students}
 * sont gardés en mémoire jusqu'à l'appel de {@link #bulletin} pour le même étudiant (qui les retire), ou jusqu'au
 * début de la sync suivante ({@link #currentSemesters}).</li>
 * </ul>
 * Les erreurs systémiques de ScoDoc (droits, indisponibilité) remontent telles quelles ; un étudiant isolé dont
 * le bulletin est introuvable est écarté avec un log (etudid seulement).
 */
@Component
@ConditionalOnProperty(name = "evalio.grades-source", havingValue = "scodoc")
public class ScoDocGradesSource implements GradesSource {

	static final int MAX_BULLETINS_FOR_PROGRAMME = 3;

	private static final Logger log = LoggerFactory.getLogger(ScoDocGradesSource.class);

	private final ScoDocClient client;
	private final ScoDocMapper mapper;
	private final Clock clock;
	private final String defaultDeptAcronym;

	/** Bulletins déjà lus, en attente de {@link #bulletin}. */
	private final Map<BulletinKey, BulletinDto> prefetched = new ConcurrentHashMap<>();

	public ScoDocGradesSource(ScoDocClient client, ScoDocMapper mapper, Clock clock, EvalioProperties properties) {
		this.client = client;
		this.mapper = mapper;
		this.clock = clock;
		this.defaultDeptAcronym = properties.scodoc().dept().strip();
	}

	@Override
	public List<SourceSemester> currentSemesters() {
		prefetched.clear();
		List<SourceSemester> semesters = new ArrayList<>();
		for (FormSemestreDto formsemestre : client.formsemestresCourants()) {
			try {
				semesters.add(mapper.mapSemester(formsemestre, defaultDeptAcronym));
			}
			catch (IllegalArgumentException | NullPointerException ex) {
				log.warn("Formsemestre ScoDoc {} ignoré : {}", formsemestre.id(), ex.getMessage());
			}
		}
		return semesters;
	}

	@Override
	public SourceProgramme programme(SourceSemester semester) {
		return mapper.mapProgramme(client.programme(semester.externalId()), sampleBulletin(semester));
	}

	@Override
	public List<SourceStudent> students(SourceSemester semester) {
		List<SourceStudent> students = new ArrayList<>();
		for (EtudiantDto etudiant : client.etudiants(semester.externalId())) {
			if (etudiant.codeNip() == null || etudiant.codeNip().isBlank()) {
				log.warn("Étudiant ScoDoc {} sans NIP ignoré (formsemestre {})", etudiant.id(), semester.externalId());
				continue;
			}
			BulletinDto bulletin = prefetchedOrFetch(etudiant.id(), semester.externalId());
			if (bulletin == null) {
				continue;
			}
			prefetched.put(new BulletinKey(semester.externalId(), etudiant.id()), bulletin);
			String email = (bulletin.etudiant() != null) ? bulletin.etudiant().email() : null;
			EtudiantDto identity = new EtudiantDto(etudiant.id(), etudiant.codeNip(), email, etudiant.prenom(),
					etudiant.nom(), etudiant.groups());
			students.add(mapper.mapStudent(identity, mapper.groupOf(etudiant)));
		}
		return students;
	}

	@Override
	public SourceBulletin bulletin(SourceSemester semester, SourceStudent student) {
		BulletinDto bulletin = prefetched.remove(new BulletinKey(semester.externalId(), student.externalId()));
		if (bulletin == null) {
			bulletin = client.bulletin(student.externalId(), semester.externalId());
		}
		return mapper.mapBulletin(bulletin, LocalDate.now(clock));
	}

	/** Nombre de bulletins gardés en mémoire (tests). */
	int prefetchedCount() {
		return prefetched.size();
	}

	/** Premier bulletin publié parmi les premiers inscrits, sinon {@code null} (programme sans évaluations). */
	private @Nullable BulletinDto sampleBulletin(SourceSemester semester) {
		int attempts = 0;
		for (EtudiantDto etudiant : client.etudiants(semester.externalId())) {
			if (attempts++ >= MAX_BULLETINS_FOR_PROGRAMME) {
				break;
			}
			BulletinDto bulletin = prefetchedOrFetch(etudiant.id(), semester.externalId());
			if (bulletin == null) {
				continue;
			}
			prefetched.put(new BulletinKey(semester.externalId(), etudiant.id()), bulletin);
			if (bulletin.publie()) {
				return bulletin;
			}
		}
		log.info("Aucun bulletin publié pour le formsemestre {} : programme sans évaluations", semester.externalId());
		return null;
	}

	private @Nullable BulletinDto prefetchedOrFetch(long etudid, long formsemestreId) {
		BulletinDto cached = prefetched.get(new BulletinKey(formsemestreId, etudid));
		if (cached != null) {
			return cached;
		}
		try {
			return client.bulletin(etudid, formsemestreId);
		}
		catch (ScoDocNotFoundException ex) {
			log.warn("Bulletin introuvable pour l'étudiant ScoDoc {} (formsemestre {}) : étudiant ignoré", etudid,
					formsemestreId);
			return null;
		}
	}

	private record BulletinKey(long formsemestreId, long etudid) {
	}

}
