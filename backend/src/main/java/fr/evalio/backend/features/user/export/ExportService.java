package fr.evalio.backend.features.user.export;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.features.catalog.Evaluation;
import fr.evalio.backend.features.catalog.Semester;
import fr.evalio.backend.features.catalog.SemesterRepository;
import fr.evalio.backend.features.grades.DashboardService;
import fr.evalio.backend.features.grades.Enrollment;
import fr.evalio.backend.features.grades.EnrollmentRepository;
import fr.evalio.backend.features.grades.GradeRepository;
import fr.evalio.backend.features.grades.OfficialAverageRepository;
import fr.evalio.backend.features.grades.Student;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import fr.evalio.backend.features.user.MeService;
import fr.evalio.backend.features.user.SettingsService;
import fr.evalio.backend.features.user.export.ExportDto.AccountExport;
import fr.evalio.backend.features.user.export.ExportDto.EnrollmentExport;
import fr.evalio.backend.features.user.export.ExportDto.GradeExport;
import fr.evalio.backend.features.user.export.ExportDto.OfficialAverageExport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assemble l'export RGPD d'un compte. Tout est chargé par le {@code userId} et le {@code studentId} du
 * <strong>principal</strong> : aucun identifiant ne vient de la requête, donc aucune donnée d'un autre compte ne peut
 * entrer dans le fichier. Lecture seule : l'export ne crée rien (même pas la ligne de réglages d'un compte qui n'en a
 * jamais eu, voir {@link SettingsService#find}).
 *
 * <p>
 * Un compte sans étudiant lié (admin) reçoit un export réduit à son compte et à ses réglages : ce sont bien des données
 * personnelles qu'Evalio détient, le droit d'accès s'applique, et il n'y a simplement rien d'autre à exporter.
 *
 * <p>
 * Réutilise {@link MeService#profile} (profil), {@link SettingsService} (réglages) et les dépôts des services
 * {@code Module/Ue/DashboardService} ; le {@code lastSyncAt} est calculé comme dans {@link DashboardService}.
 */
@Service
@Transactional(readOnly = true)
public class ExportService {

	private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.FRANCE);

	private final AppUserRepository users;

	private final StudentRepository students;

	private final MeService meService;

	private final SettingsService settingsService;

	private final SemesterRepository semesters;

	private final EnrollmentRepository enrollments;

	private final GradeRepository grades;

	private final OfficialAverageRepository averages;

	private final SyncRunRepository syncRuns;

	private final EvalioProperties properties;

	private final Clock clock;

	public ExportService(AppUserRepository users, StudentRepository students, MeService meService,
			SettingsService settingsService, SemesterRepository semesters, EnrollmentRepository enrollments,
			GradeRepository grades, OfficialAverageRepository averages, SyncRunRepository syncRuns,
			EvalioProperties properties, Clock clock) {
		this.users = users;
		this.students = students;
		this.meService = meService;
		this.settingsService = settingsService;
		this.semesters = semesters;
		this.enrollments = enrollments;
		this.grades = grades;
		this.averages = averages;
		this.syncRuns = syncRuns;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * @param me le principal : seul {@code userId} et {@code studentId} sont lus
	 * @throws NotFoundException 404 si le compte (ou la fiche étudiant liée) n'existe plus
	 */
	public ExportDto export(EvalioPrincipal me) {
		AppUser user = users.findById(me.userId()).orElseThrow(() -> new NotFoundException("Compte introuvable."));
		AccountExport account = new AccountExport(user.getRole().name(), user.getCreatedAt(), user.getLastLoginAt(),
				user.getPreviousLoginAt());
		Instant lastSyncAt = syncRuns.findFirstByStatusInOrderByFinishedAtDesc(DashboardService.USABLE_RUNS)
			.map(SyncRun::getFinishedAt)
			.orElse(null);
		var settings = settingsService.find(me.userId());
		String controller = properties.institution().campus() + ", Université de Montpellier";

		if (!me.hasStudent()) {
			return new ExportDto(Instant.now(clock), account, null, settings, List.of(), List.of(), List.of(),
					lastSyncAt, null, notice(controller, null));
		}

		UUID studentId = me.requireStudentId();
		Student student = students.findById(studentId)
			.orElseThrow(() -> NotFoundException.student("Fiche étudiant introuvable."));
		LocalDate purgeOn = student.getAcademicYear().getPurgeOn();
		return new ExportDto(Instant.now(clock), account, meService.profile(studentId), settings,
				enrollments(studentId), grades(studentId), officialAverages(studentId), lastSyncAt, purgeOn,
				notice(controller, purgeOn));
	}

	private List<EnrollmentExport> enrollments(UUID studentId) {
		Map<UUID, Enrollment> bySemester = enrollments.findByStudent(studentId)
			.stream()
			.collect(Collectors.toMap(e -> e.getId().semesterId(), Function.identity()));
		// Déjà triés du plus ancien au plus récent ; l'année universitaire est chargée avec le semestre.
		return semesters.findForStudent(studentId).stream().map(semester -> {
			Enrollment enrollment = bySemester.get(semester.getId());
			return new EnrollmentExport(semester.getId(), semester.getCode(), semester.getLabel(),
					semester.getAcademicYear().getLabel(), semester.getStartDate(), semester.getEndDate(),
					enrollment.getGroupLabel(), enrollment.getState().name());
		}).toList();
	}

	private List<GradeExport> grades(UUID studentId) {
		return grades.findAllForStudent(studentId).stream().map(grade -> {
			Evaluation evaluation = grade.getEvaluation();
			Semester semester = evaluation.getModule().getSemester();
			return new GradeExport(semester.getId(), semester.getCode(), evaluation.getModule().getCode(),
					evaluation.getModule().getTitle(), evaluation.getTitle(), evaluation.getType().dbValue(),
					evaluation.getEvalDate(), evaluation.getCoefficient(), grade.getStatus().name(), grade.getScore(),
					grade.getMaxScore(), grade.getFirstSeenAt(), grade.getUpdatedAt());
		}).toList();
	}

	private List<OfficialAverageExport> officialAverages(UUID studentId) {
		return averages.findAllForStudent(studentId).stream().map(average -> {
			Semester semester = average.getSemester();
			return new OfficialAverageExport(semester.getId(), semester.getCode(), average.getScope().name(),
					average.getUe() != null ? average.getUe().getCode() : null,
					average.getUe() != null ? average.getUe().getTitle() : null,
					average.getModule() != null ? average.getModule().getCode() : null,
					average.getModule() != null ? average.getModule().getTitle() : null, average.getValue(),
					average.getRank());
		}).toList();
	}

	/** Rappel en français : source, responsable de traitement et, pour un étudiant, date de purge prévue. */
	static String notice(String controller, LocalDate purgeOn) {
		String base = "Export des données qu'Evalio détient sur votre compte (droit d'accès et de portabilité, RGPD "
				+ "art. 15 et 20). Les notes et l'identité d'étudiant proviennent de ScoDoc, l'outil de gestion des "
				+ "notes de l'IUT. Responsable de traitement : " + controller + ".";
		if (purgeOn == null) {
			return base + " Aucune fiche étudiant n'est liée à ce compte : seuls le compte et ses réglages figurent "
					+ "dans cet export.";
		}
		return base + " Vos données d'étudiant seront supprimées le " + LONG_DATE.format(purgeOn)
				+ " (purge annuelle).";
	}

}
