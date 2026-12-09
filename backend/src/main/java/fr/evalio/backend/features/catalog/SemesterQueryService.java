package fr.evalio.backend.features.catalog;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.features.catalog.dto.SemesterDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lecture des semestres d'un étudiant. Point d'entrée de l'isolation étudiant pour toutes les routes
 * {@code /api/me/**} qui portent sur un semestre : {@link #requireEnrolled(UUID, UUID)}.
 */
@Service
public class SemesterQueryService {

	private final SemesterRepository semesters;

	private final Clock clock;

	public SemesterQueryService(SemesterRepository semesters, Clock clock) {
		this.semesters = semesters;
		this.clock = clock;
	}

	/**
	 * Les semestres où l'étudiant est inscrit, du plus ancien au plus récent ({@code startDate}). Liste vide (pas
	 * d'erreur) s'il n'a aucune inscription.
	 *
	 * <p>
	 * {@code isCurrent} : voir {@link #containing(List, LocalDate)} ; au plus un semestre le porte.
	 */
	@Transactional(readOnly = true)
	public List<SemesterDto> semestersOf(UUID studentId) {
		List<Semester> enrolled = semesters.findForStudent(studentId);
		UUID currentId = containing(enrolled, LocalDate.now(clock)).map(Semester::getId).orElse(null);
		return enrolled.stream().map(semester -> toDto(semester, semester.getId().equals(currentId))).toList();
	}

	/**
	 * Le semestre, seulement si l'étudiant y est inscrit (son {@code academicYear} est chargé). À utiliser en tête de
	 * toute route {@code /api/me/**} qui reçoit un {@code semesterId} (issues 21 à 24).
	 *
	 * <p>
	 * Contrat : le {@code studentId} vient du principal ({@code EvalioPrincipal#requireStudentId()}), jamais de la
	 * requête. Semestre inconnu <strong>et</strong> semestre d'un autre étudiant donnent la même
	 * {@link NotFoundException} (404 {@code NOT_FOUND}, même message) : on ne révèle pas qu'il existe. À appeler dans
	 * la transaction de l'appelant (ou seul : la méthode ouvre alors sa propre transaction en lecture).
	 *
	 * @throws NotFoundException 404 si le semestre n'existe pas ou si l'étudiant n'y est pas inscrit
	 */
	@Transactional(readOnly = true)
	public Semester requireEnrolled(UUID semesterId, UUID studentId) {
		return semesters.findSemesterForStudent(semesterId, studentId)
			.orElseThrow(() -> new NotFoundException("Semestre introuvable."));
	}

	/**
	 * Le semestre sous forme de DTO (avec {@code isCurrent}, comme dans {@link #semestersOf(UUID)}), seulement si
	 * l'étudiant y est inscrit. Même contrat que {@link #requireEnrolled(UUID, UUID)} : le {@code studentId} vient du
	 * principal, et semestre inconnu <strong>ou</strong> d'un autre étudiant donnent la même 404. Une seule requête
	 * (celle de {@link #semestersOf(UUID)}) : {@code isCurrent} dépend des autres semestres de l'étudiant, d'où cette
	 * méthode plutôt que {@code requireEnrolled} suivi d'un calcul à part (tableau de bord, issue 23).
	 *
	 * @throws NotFoundException 404 si le semestre n'existe pas ou si l'étudiant n'y est pas inscrit
	 */
	@Transactional(readOnly = true)
	public SemesterDto requireEnrolledDto(UUID semesterId, UUID studentId) {
		return semestersOf(studentId).stream()
			.filter(semester -> semester.id().equals(semesterId))
			.findFirst()
			.orElseThrow(() -> new NotFoundException("Semestre introuvable."));
	}

	/**
	 * Le semestre qui contient {@code today} (bornes incluses) parmi {@code enrolled} ; le plus récent (plus grande
	 * date de début) si plusieurs se chevauchent ; vide si aucun ne contient la date. Définition unique de « courant »,
	 * partagée avec {@code GET /api/me} ({@code MeService}) : {@code isCurrent} de cet endpoint en est la forme
	 * stricte, alors que {@code currentSemesterId} du profil retombe sur le semestre le plus récent quand aucun ne
	 * contient la date (été, avant la rentrée) afin d'avoir toujours un groupe à afficher.
	 */
	public static Optional<Semester> containing(List<Semester> enrolled, LocalDate today) {
		return enrolled.stream()
			.filter(semester -> !today.isBefore(semester.getStartDate()) && !today.isAfter(semester.getEndDate()))
			.max(Comparator.comparing(Semester::getStartDate));
	}

	private static SemesterDto toDto(Semester semester, boolean current) {
		return new SemesterDto(semester.getId(), semester.getCode(), semester.getLabel(),
				semester.getAcademicYear().getLabel(), semester.getStartDate(), semester.getEndDate(), current);
	}

}
