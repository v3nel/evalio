package fr.evalio.backend.features.sync;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import fr.evalio.backend.features.catalog.CatalogRef;
import fr.evalio.backend.features.catalog.EvaluationRepository;
import fr.evalio.backend.features.catalog.EvaluationUeWeightRepository;
import fr.evalio.backend.features.catalog.ModuleRepository;
import fr.evalio.backend.features.catalog.ModuleUeCoefficientRepository;
import fr.evalio.backend.features.catalog.SemesterRepository;
import fr.evalio.backend.features.catalog.UeRepository;
import fr.evalio.backend.features.grades.EnrollmentRepository;
import fr.evalio.backend.features.grades.EnrollmentState;
import fr.evalio.backend.features.grades.GradeRepository;
import fr.evalio.backend.features.grades.OfficialAverageRepository;
import fr.evalio.backend.features.grades.StudentRepository;
import fr.evalio.backend.features.sync.source.SourceAverage;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceEvaluation;
import fr.evalio.backend.features.sync.source.SourceGrade;
import fr.evalio.backend.features.sync.source.SourceModule;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import fr.evalio.backend.features.sync.source.SourceUe;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Écritures de la synchronisation, chacune dans sa transaction : le référentiel d'un semestre, puis le bulletin d'
 * <b>un</b> étudiant. Aucun appel HTTP ici : {@link SyncService} lit la source d'abord, hors transaction, et appelle
 * ces méthodes via le proxy Spring (une transaction par appel).
 *
 * <p>Toutes les écritures sont des upserts natifs idempotents : rejouer la même source ne modifie aucune ligne.
 *
 * <p>Le référentiel n'est jamais supprimé par la sync, seulement ajouté ou mis à jour : le programme ScoDoc ne
 * contient pas toujours toutes les évaluations (elles sont lues dans un bulletin témoin, et un parcours peut en avoir
 * d'autres) ; supprimer « ce qui manque » effacerait en cascade des notes valides. Le ménage est fait par la purge
 * annuelle. Seuls les coefficients et poids d'un module ou d'une évaluation <b>présents</b> dans le programme sont
 * alignés sur la source.
 */
@Component
public class SyncWriter {

	private static final Logger log = LoggerFactory.getLogger(SyncWriter.class);

	private final AcademicYearRepository academicYears;
	private final SemesterRepository semesters;
	private final UeRepository ues;
	private final ModuleRepository modules;
	private final ModuleUeCoefficientRepository coefficients;
	private final EvaluationRepository evaluations;
	private final EvaluationUeWeightRepository weights;
	private final StudentRepository students;
	private final EnrollmentRepository enrollments;
	private final GradeRepository grades;
	private final OfficialAverageRepository averages;
	private final EvalioProperties properties;

	public SyncWriter(AcademicYearRepository academicYears, SemesterRepository semesters, UeRepository ues,
			ModuleRepository modules, ModuleUeCoefficientRepository coefficients, EvaluationRepository evaluations,
			EvaluationUeWeightRepository weights, StudentRepository students, EnrollmentRepository enrollments,
			GradeRepository grades, OfficialAverageRepository averages, EvalioProperties properties) {
		this.academicYears = academicYears;
		this.semesters = semesters;
		this.ues = ues;
		this.modules = modules;
		this.coefficients = coefficients;
		this.evaluations = evaluations;
		this.weights = weights;
		this.students = students;
		this.enrollments = enrollments;
		this.grades = grades;
		this.averages = averages;
		this.properties = properties;
	}

	/**
	 * Upsert academic_year, semester, UE, modules, coefficients, évaluations et poids d'un semestre.
	 *
	 * @return les uuid du semestre, de ses UE, modules et évaluations, pour l'écriture des bulletins
	 */
	@Transactional
	public SemesterCatalog upsertCatalog(SourceSemester semester, SourceProgramme programme) {
		AcademicYearDates year = AcademicYearDates.of(semester.academicYear(), properties.retention().purgeDate());
		academicYears.insertIfAbsent(year.label(), year.startDate(), year.endDate(), year.purgeOn());
		UUID yearId = academicYears.findIdByLabel(year.label()).orElseThrow();

		semesters.upsert(semester.externalId(), yearId, semester.code(), semester.label(), semester.startDate(),
				semester.endDate(), semester.deptAcronym());
		UUID semesterId = semesters.findIdByScodocFormsemestreId(semester.externalId()).orElseThrow();

		for (SourceUe ue : programme.ues()) {
			ues.upsert(semesterId, ue.externalId(), ue.code(), ue.title(), ue.ects(), ue.position());
		}
		Map<String, UUID> ueIds = idsByCode(ues.findRefsBySemester(semesterId),
				programme.ues().stream().collect(codeToExternalId(SourceUe::code, SourceUe::externalId)));

		for (SourceModule module : programme.modules()) {
			modules.upsert(semesterId, module.externalId(), module.code(), module.title(), module.kind().name(),
					module.position());
		}
		Map<String, UUID> moduleIds = idsByCode(modules.findRefsBySemester(semesterId),
				programme.modules().stream().collect(codeToExternalId(SourceModule::code, SourceModule::externalId)));

		for (SourceModule module : programme.modules()) {
			UUID moduleId = moduleIds.get(module.code());
			Set<UUID> kept = new HashSet<>();
			module.coefficientByUeCode().forEach((ueCode, coefficient) -> {
				UUID ueId = ueIds.get(ueCode);
				if (ueId == null) {
					log.warn("Coefficient ignoré : UE inconnue pour le moduleimpl {} (formsemestre {})",
							module.externalId(), semester.externalId());
					return;
				}
				coefficients.upsert(moduleId, ueId, coefficient);
				kept.add(ueId);
			});
			if (kept.isEmpty()) {
				coefficients.deleteAllOfModule(moduleId);
			}
			else {
				coefficients.deleteOthers(moduleId, kept);
			}
		}

		List<SourceEvaluation> writtenEvaluations = new ArrayList<>();
		for (SourceEvaluation evaluation : programme.evaluations()) {
			UUID moduleId = moduleIds.get(evaluation.moduleCode());
			if (moduleId == null) {
				log.warn("Évaluation {} ignorée : module inconnu (formsemestre {})", evaluation.externalId(),
						semester.externalId());
				continue;
			}
			evaluations.upsert(evaluation.externalId(), moduleId, evaluation.title(), evaluation.type().dbValue(),
					evaluation.sourceType(), evaluation.date(), evaluation.coefficient());
			writtenEvaluations.add(evaluation);
		}
		Map<Long, UUID> evaluationIds = evaluations.findRefsBySemester(semesterId)
			.stream()
			.collect(Collectors.toMap(CatalogRef::externalId, CatalogRef::id, (first, second) -> first));

		for (SourceEvaluation evaluation : writtenEvaluations) {
			UUID evaluationId = evaluationIds.get(evaluation.externalId());
			Set<UUID> kept = new HashSet<>();
			evaluation.weightByUeCode().forEach((ueCode, weight) -> {
				UUID ueId = ueIds.get(ueCode);
				if (ueId == null) {
					log.warn("Poids ignoré : UE inconnue pour l'évaluation {} (formsemestre {})",
							evaluation.externalId(), semester.externalId());
					return;
				}
				weights.upsert(evaluationId, ueId, weight);
				kept.add(ueId);
			});
			if (kept.isEmpty()) {
				weights.deleteAllOfEvaluation(evaluationId);
			}
			else {
				weights.deleteOthers(evaluationId, kept);
			}
		}
		return new SemesterCatalog(semesterId, yearId, ueIds, moduleIds, evaluationIds);
	}

	/**
	 * Upsert student, enrollment, notes et moyennes officielles d'<b>un</b> étudiant pour un semestre.
	 *
	 * <p>Bulletin publié : ScoDoc est la source de vérité, les notes et moyennes de ce semestre absentes du bulletin
	 * sont supprimées. Bulletin <b>non publié</b> : il ne contient ni note ni moyenne ; l'absence de données ne veut
	 * pas dire « plus de notes » (l'IUT peut dépublier le temps d'une correction), donc on ne touche à rien.
	 *
	 * <p>Une note d'une évaluation inconnue du référentiel (évaluation d'un autre parcours que celui du bulletin
	 * témoin) est ignorée et comptée, sans faire échouer le bulletin.
	 */
	@Transactional
	public BulletinWriteResult upsertStudentBulletin(SemesterCatalog catalog, SourceStudent student,
			SourceBulletin bulletin) {
		students.upsert(student.externalId(), student.nip(), student.email(), student.firstName(),
				student.lastName(), catalog.academicYearId());
		UUID studentId = students.findIdByScodocEtudid(student.externalId()).orElseThrow();
		// la source ne renvoie que les inscrits (état I) : un démissionnaire n'est plus synchronisé
		enrollments.upsert(studentId, catalog.semesterId(), student.group(), EnrollmentState.I.name());

		if (!bulletin.published()) {
			return BulletinWriteResult.unpublished();
		}

		int upserted = 0;
		Set<UUID> keptEvaluations = new HashSet<>();
		Set<Long> unknownEvaluations = new LinkedHashSet<>();
		for (SourceGrade grade : bulletin.grades()) {
			UUID evaluationId = catalog.evaluationIds().get(grade.evaluationExternalId());
			if (evaluationId == null) {
				unknownEvaluations.add(grade.evaluationExternalId());
				continue;
			}
			if (keptEvaluations.add(evaluationId)) {
				upserted += grades.upsert(studentId, evaluationId, grade.status().name(), grade.score(),
						grade.maxScore());
			}
		}
		int deleted = keptEvaluations.isEmpty()
				? grades.deleteAllInSemester(studentId, catalog.semesterId())
				: grades.deleteOthersInSemester(studentId, catalog.semesterId(), keptEvaluations);
		if (!unknownEvaluations.isEmpty()) {
			log.debug("Étudiant ScoDoc {} : {} note(s) ignorée(s), évaluations inconnues {}", student.externalId(),
					unknownEvaluations.size(), unknownEvaluations);
		}

		writeAverages(catalog, studentId, student.externalId(), bulletin.averages());
		return new BulletinWriteResult(true, upserted, deleted, unknownEvaluations.size());
	}

	private void writeAverages(SemesterCatalog catalog, UUID studentId, long etudid, List<SourceAverage> source) {
		Set<AverageKey> kept = new HashSet<>();
		for (SourceAverage average : source) {
			UUID ueId = (average.ueCode() != null) ? catalog.ueIds().get(average.ueCode()) : null;
			UUID moduleId = (average.moduleCode() != null) ? catalog.moduleIds().get(average.moduleCode()) : null;
			if ((average.ueCode() != null && ueId == null) || (average.moduleCode() != null && moduleId == null)) {
				log.debug("Étudiant ScoDoc {} : moyenne {} ignorée (UE ou module inconnu)", etudid, average.scope());
				continue;
			}
			if (kept.add(new AverageKey(average.scope().name(), ueId, moduleId))) {
				averages.upsert(studentId, catalog.semesterId(), average.scope().name(), ueId, moduleId,
						average.value(), average.promoAvg(), average.promoCount(), average.rank());
			}
		}
		List<UUID> obsolete = averages.findKeysByStudentAndSemester(studentId, catalog.semesterId())
			.stream()
			.filter(key -> !kept.contains(new AverageKey(key.getScope(), key.getUeId(), key.getModuleId())))
			.map(OfficialAverageRepository.AverageKey::getId)
			.toList();
		if (!obsolete.isEmpty()) {
			averages.deleteAllByIdInBatch(obsolete);
		}
	}

	/**
	 * uuid indexés par code : d'abord les éléments du programme courant (via leur id source), puis ceux déjà en base
	 * pour ce semestre (run précédent). À code égal, le programme courant gagne.
	 */
	private static Map<String, UUID> idsByCode(List<CatalogRef> refs, Map<String, Long> programmeExternalIds) {
		Map<Long, UUID> byExternalId = refs.stream()
			.collect(Collectors.toMap(CatalogRef::externalId, CatalogRef::id, (first, second) -> first));
		Map<String, UUID> byCode = new HashMap<>();
		programmeExternalIds.forEach((code, externalId) -> {
			UUID id = byExternalId.get(externalId);
			if (id != null) {
				byCode.put(code, id);
			}
		});
		refs.forEach(ref -> byCode.putIfAbsent(ref.code(), ref.id()));
		return byCode;
	}

	private static <T> Collector<T, ?, Map<String, Long>> codeToExternalId(
			Function<T, String> code, Function<T, Long> externalId) {
		return Collectors.toMap(code, externalId, (first, second) -> first);
	}

	/** Clé fonctionnelle d'une moyenne officielle (contrainte {@code uq_official_average}). */
	private record AverageKey(String scope, @Nullable UUID ueId, @Nullable UUID moduleId) {

		AverageKey {
			Objects.requireNonNull(scope, "scope");
		}

	}

}
