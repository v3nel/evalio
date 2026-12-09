package fr.evalio.backend.features.user;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.grades.StudentRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Rapprochement d'une identité CAS de l'ENT avec <strong>un</strong> étudiant synchronisé depuis ScoDoc.
 *
 * <p>
 * Règles (dans cet ordre, la première clé présente décide seule) :
 * <ol>
 * <li><b>NIP</b> : attribut CAS {@code evalio.cas.attributes.nip} (défaut {@code supannEtuId}) comparé exactement à
 * {@code student.nip} (le {@code code_nip} de ScoDoc). Clé la plus fiable : si le CAS fournit un NIP, on ne se rabat
 * <em>jamais</em> sur l'e-mail, même si le NIP ne trouve personne (sinon un e-mail pourrait rattacher un compte dont
 * le NIP contredit la fiche).</li>
 * <li><b>E-mail</b>, seulement si le CAS ne fournit aucun NIP : attribut {@code evalio.cas.attributes.email} (défaut
 * {@code mail}) comparé à {@code student.email} (l'e-mail institutionnel de ScoDoc), sans tenir compte de la
 * casse.</li>
 * </ol>
 * Dans les deux cas, seuls comptent les étudiants inscrits à un semestre du département synchronisé
 * ({@code semester.dept_acronym = evalio.scodoc.dept} : les NIP ne sont uniques qu'au sein d'un département) et dont
 * l'année universitaire n'a pas atteint sa date de purge. Zéro ou plusieurs résultats : aucun lien (on ne devine
 * jamais). Jamais de rapprochement sur le nom ou le prénom.
 *
 * <p>
 * Si l'étudiant n'est pas encore synchronisé, aucun lien n'est créé et le rapprochement est retenté au login suivant.
 */
@Component
public class StudentLinker {

	private static final Logger log = LoggerFactory.getLogger(StudentLinker.class);

	private final StudentRepository students;

	private final EvalioProperties props;

	private final Clock clock;

	public StudentLinker(StudentRepository students, EvalioProperties props, Clock clock) {
		this.students = students;
		this.props = props;
		this.clock = clock;
	}

	/** Clé qui a permis le rapprochement (tracée dans {@code audit_log}, jamais sa valeur). */
	public enum LinkKey {
		NIP, EMAIL
	}

	public record Match(UUID studentId, LinkKey key) {
	}

	/** Identifiant de l'étudiant correspondant, ou vide si aucun ou plusieurs étudiants correspondent. */
	public Optional<UUID> findStudentId(@Nullable String nip, @Nullable String email) {
		return match(nip, email).map(Match::studentId);
	}

	/** Comme {@link #findStudentId}, en précisant la clé utilisée. */
	public Optional<Match> match(@Nullable String nip, @Nullable String email) {
		String dept = props.scodoc().dept();
		LocalDate today = LocalDate.now(clock);
		String cleanNip = clean(nip);
		if (cleanNip != null) {
			return unique(students.findLinkableIdsByNip(cleanNip, dept, today), LinkKey.NIP);
		}
		String cleanEmail = clean(email);
		if (cleanEmail != null) {
			return unique(students.findLinkableIdsByEmail(cleanEmail, dept, today), LinkKey.EMAIL);
		}
		log.info("Rapprochement étudiant impossible : ni NIP ni e-mail fourni par le CAS");
		return Optional.empty();
	}

	private static Optional<Match> unique(List<UUID> ids, LinkKey key) {
		if (ids.size() == 1) {
			return Optional.of(new Match(ids.getFirst(), key));
		}
		if (ids.size() > 1) {
			// Jamais la valeur de la clé dans les logs : seulement le type et le nombre de candidats.
			log.warn("Rapprochement étudiant ambigu par {} : {} candidats, aucun lien créé", key, ids.size());
		}
		else {
			log.info("Aucun étudiant synchronisé ne correspond par {} : lien retenté au prochain login", key);
		}
		return Optional.empty();
	}

	private static @Nullable String clean(@Nullable String value) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}

}
