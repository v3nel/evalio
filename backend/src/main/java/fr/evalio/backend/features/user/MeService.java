package fr.evalio.backend.features.user;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.catalog.Semester;
import fr.evalio.backend.features.catalog.SemesterQueryService;
import fr.evalio.backend.features.catalog.SemesterRepository;
import fr.evalio.backend.features.grades.Enrollment;
import fr.evalio.backend.features.grades.EnrollmentId;
import fr.evalio.backend.features.grades.EnrollmentRepository;
import fr.evalio.backend.features.grades.Student;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.user.dto.StudentProfileDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profil de l'étudiant connecté ({@code GET /api/me}). */
@Service
public class MeService {

	private final StudentRepository students;

	private final SemesterRepository semesters;

	private final EnrollmentRepository enrollments;

	private final EvalioProperties properties;

	private final Clock clock;

	public MeService(StudentRepository students, SemesterRepository semesters, EnrollmentRepository enrollments,
			EvalioProperties properties, Clock clock) {
		this.students = students;
		this.semesters = semesters;
		this.enrollments = enrollments;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * @param studentId l'étudiant du principal ({@code EvalioPrincipal#requireStudentId()}), jamais une valeur venue de
	 * la requête
	 * @throws NotFoundException 404 {@code STUDENT_NOT_FOUND} si la fiche n'existe plus (purge entre deux requêtes)
	 */
	@Transactional(readOnly = true)
	public StudentProfileDto profile(UUID studentId) {
		Student student = students.findById(studentId)
			.orElseThrow(() -> NotFoundException.student("Fiche étudiant introuvable."));
		Optional<Semester> current = currentSemester(semesters.findForStudent(studentId), LocalDate.now(clock));
		UUID currentSemesterId = current.map(Semester::getId).orElse(null);
		String group = current
			.flatMap(semester -> enrollments.findById(new EnrollmentId(studentId, semester.getId())))
			.map(Enrollment::getGroupLabel)
			.orElse(null);
		EvalioProperties.Institution institution = properties.institution();
		return new StudentProfileDto(
				student.getFirstName(),
				student.getLastName(),
				student.getEmail(),
				student.getNip(),
				institution.formation(),
				group,
				institution.campus(),
				currentSemesterId);
	}

	/**
	 * Semestre courant parmi ceux de l'étudiant : celui qui contient {@code today} (bornes incluses ; le plus récent si
	 * plusieurs se chevauchent, voir {@link SemesterQueryService#containing}), sinon le plus récent (plus grande date
	 * de début). Vide si l'étudiant n'a aucune inscription.
	 *
	 * <p>
	 * {@code isCurrent} de {@code GET /api/me/semesters} désigne le même semestre quand l'un d'eux contient la date ;
	 * la seule différence est le repli : ici le plus récent, là aucun.
	 */
	static Optional<Semester> currentSemester(List<Semester> enrolled, LocalDate today) {
		Optional<Semester> containingToday = SemesterQueryService.containing(enrolled, today);
		return containingToday.isPresent() ? containingToday
				: enrolled.stream().max(Comparator.comparing(Semester::getStartDate));
	}

}
