package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.Evaluation;
import fr.evalio.backend.features.catalog.Module;
import fr.evalio.backend.features.catalog.ModuleRepository;
import fr.evalio.backend.features.catalog.ModuleUeCoefficient;
import fr.evalio.backend.features.catalog.ModuleUeCoefficientRepository;
import fr.evalio.backend.features.catalog.SemesterQueryService;
import fr.evalio.backend.features.grades.calc.CalcGrade;
import fr.evalio.backend.features.grades.calc.FormulaFormatter;
import fr.evalio.backend.features.grades.calc.GradeCalculator;
import fr.evalio.backend.features.grades.calc.ModuleAverage;
import fr.evalio.backend.features.grades.dto.EvaluationDto;
import fr.evalio.backend.features.grades.dto.GradeDto;
import fr.evalio.backend.features.grades.dto.ModuleDetailDto;
import fr.evalio.backend.features.grades.dto.ModuleSummaryDto;
import fr.evalio.backend.features.grades.dto.UeContributionDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liste et détail des ressources et SAÉ d'un étudiant ({@code GET /api/me/ressources}). Les règles de calcul sont
 * celles de {@link GradeCalculator} (voir {@code docs/calcul-moyennes.md}) : ce service charge les données, choisit
 * entre moyenne officielle et calcul local, applique le seuil de confidentialité de la promo et assemble les DTO.
 *
 * <p>
 * {@code @Transactional(readOnly = true)} sur la classe : toutes les méthodes publiques ne font que lire ; une seule
 * transaction donne une vue cohérente (une synchronisation concurrente ne peut pas mélanger notes avant/après dans une
 * même réponse), permet à Hibernate de ne pas suivre les modifications des entités chargées et laisse les entités
 * LAZY utilisables pendant l'assemblage.
 *
 * <p>
 * Réutilisation (issues 22 et 23) : {@link #list(UUID, UUID)} renvoie pour chaque module ses {@code ueContributions} ;
 * les modules d'une UE sont ceux dont une contribution a ce {@code ueId} (son {@code coefficient} dans l'UE).
 */
@Service
@Transactional(readOnly = true)
public class ModuleQueryService {

	private final SemesterQueryService semesters;

	private final ModuleRepository modules;

	private final ModuleUeCoefficientRepository coefficients;

	private final GradeRepository grades;

	private final OfficialAverageRepository averages;

	private final GradeCalculator calculator;

	private final FormulaFormatter formatter = new FormulaFormatter();

	private final NewGradePolicy newGrades;

	private final EvalioProperties properties;

	public ModuleQueryService(SemesterQueryService semesters, ModuleRepository modules,
			ModuleUeCoefficientRepository coefficients, GradeRepository grades, OfficialAverageRepository averages,
			GradeCalculator calculator, NewGradePolicy newGrades, EvalioProperties properties) {
		this.semesters = semesters;
		this.modules = modules;
		this.coefficients = coefficients;
		this.grades = grades;
		this.averages = averages;
		this.calculator = calculator;
		this.newGrades = newGrades;
		this.properties = properties;
	}

	/**
	 * Ressources et SAÉ d'un semestre de l'étudiant, dans l'ordre du programme. Six requêtes au plus quel que soit le
	 * nombre de modules : semestre, modules, contributions aux UE, notes, moyennes officielles.
	 *
	 * @throws NotFoundException 404 si le semestre n'existe pas ou si l'étudiant n'y est pas inscrit
	 */
	public List<ModuleSummaryDto> list(UUID semesterId, UUID studentId) {
		semesters.requireEnrolled(semesterId, studentId);
		List<Module> semesterModules = modules.findBySemesterForStudent(semesterId, studentId);
		if (semesterModules.isEmpty()) {
			return List.of();
		}
		Map<UUID, List<UeContributionDto>> contributions = contributionsByModule(
				coefficients.findBySemesterWithUe(semesterId));
		Map<UUID, ModuleOfficialAverage> official = new HashMap<>();
		averages.findModuleAverages(studentId, semesterId).forEach(o -> official.putIfAbsent(o.moduleId(), o));
		Map<UUID, List<CalcGrade>> gradesByModule = new HashMap<>();
		for (Grade grade : grades.findByStudentAndSemester(studentId, semesterId)) {
			Evaluation evaluation = grade.getEvaluation();
			gradesByModule.computeIfAbsent(evaluation.getModule().getId(), id -> new ArrayList<>())
				.add(toCalcGrade(evaluation, grade));
		}
		return semesterModules.stream().map(module -> {
			ModuleOfficialAverage moduleAverage = official.get(module.getId());
			ModuleAverage local = calculator.moduleAverage(gradesByModule.getOrDefault(module.getId(), List.of()));
			return summary(module, contributions.getOrDefault(module.getId(), List.of()),
					calculator.preferOfficial(moduleAverage == null ? null : moduleAverage.value(), local.average()));
		}).toList();
	}

	/**
	 * Détail d'un module : évaluations avec la note de l'étudiant (une seule requête pour les évaluations et les notes,
	 * pas de N+1), moyenne, formule, effectif et moyenne de la promo si le groupe est assez grand.
	 *
	 * @throws NotFoundException 404 si le module n'existe pas ou n'appartient pas à un semestre où l'étudiant est
	 * inscrit (même réponse dans les deux cas)
	 */
	public ModuleDetailDto detail(UUID moduleId, UUID studentId) {
		Module module = modules.findModuleForStudent(moduleId, studentId)
			.orElseThrow(() -> new NotFoundException("Ressource ou SAÉ introuvable."));
		List<EvaluationWithGrade> rows = grades.findEvaluationsWithGrades(studentId, moduleId);
		List<UeContributionDto> contributions = contributionsByModule(coefficients.findByModuleWithUe(moduleId))
			.getOrDefault(moduleId, List.of());
		ModuleOfficialAverage official = averages.findModuleAverage(studentId, moduleId).orElse(null);
		Instant newSince = newGrades.since(studentId);

		BigDecimal sumOfCoefs = rows.stream()
			.map(row -> row.evaluation().getCoefficient())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		List<EvaluationDto> evaluations = rows.stream()
			.map(row -> evaluationDto(row, sumOfCoefs, newSince))
			.toList();
		ModuleAverage local = calculator.moduleAverage(
				rows.stream().map(row -> toCalcGrade(row.evaluation(), row.grade())).toList());
		BigDecimal officialValue = official == null ? null : official.value();
		boolean promoVisible = isPromoVisible(official);

		ModuleSummaryDto summary = summary(module, contributions, calculator.preferOfficial(officialValue, local.average()));
		return new ModuleDetailDto(summary.id(), summary.code(), summary.title(), summary.kind(),
				summary.coefficient(), summary.average(), summary.ueContributions(), module.getSemester().getId(),
				evaluations, local.countedEvaluations(), local.totalEvaluations(), local.absencesAsZero(),
				promoVisible ? official.promoAvg() : null, promoVisible ? official.promoCount() : 0,
				formatter.displayedFormula(officialValue, local));
	}

	/**
	 * Confidentialité : la moyenne de la promo n'est montrée que si ScoDoc la publie (option {@code show_moypromo} :
	 * {@code promo_avg} et {@code promo_count} renseignés) <strong>et</strong> si l'effectif atteint
	 * {@code evalio.privacy.min-group-size}. Sinon ni moyenne ni effectif ne sortent.
	 */
	private boolean isPromoVisible(ModuleOfficialAverage official) {
		return official != null && official.promoAvg() != null && official.promoCount() != null
				&& official.promoCount() >= properties.privacy().minGroupSize();
	}

	private static ModuleSummaryDto summary(Module module, List<UeContributionDto> contributions, BigDecimal average) {
		BigDecimal coefficient = contributions.stream()
			.map(UeContributionDto::coefficient)
			.max(Comparator.naturalOrder())
			.orElse(BigDecimal.ZERO);
		return new ModuleSummaryDto(module.getId(), module.getCode(), module.getTitle(), module.getKind().name(),
				coefficient, average, contributions);
	}

	private static Map<UUID, List<UeContributionDto>> contributionsByModule(Collection<ModuleUeCoefficient> rows) {
		Map<UUID, List<UeContributionDto>> byModule = new HashMap<>();
		for (ModuleUeCoefficient row : rows) {
			byModule.computeIfAbsent(row.getId().moduleId(), id -> new ArrayList<>())
				.add(new UeContributionDto(row.getUe().getId(), row.getUe().getCode(), row.getUe().getTitle(),
						row.getCoefficient()));
		}
		return byModule;
	}

	private EvaluationDto evaluationDto(EvaluationWithGrade row, BigDecimal sumOfCoefs, Instant newSince) {
		Evaluation evaluation = row.evaluation();
		Grade grade = row.grade();
		GradeStatus status = status(grade);
		Instant firstSeenAt = grade == null ? null : grade.getFirstSeenAt();
		GradeDto gradeDto = new GradeDto(status.name(), grade == null ? null : grade.getScore(), maxScore(grade));
		return new EvaluationDto(evaluation.getId(), evaluation.getTitle(), evaluation.getType().dbValue(),
				evaluation.getEvalDate(), evaluation.getCoefficient(), gradeDto,
				NewGradePolicy.isNew(status, firstSeenAt, newSince),
				NewGradePolicy.isPublished(status) ? firstSeenAt : null,
				calculator.weightInModule(evaluation.getCoefficient(), sumOfCoefs));
	}

	/**
	 * La note vue par le calcul. Sans ligne {@code grade}, l'évaluation est « en attente » (ATT, exclue de la
	 * moyenne mais comptée dans {@code totalEvaluations}).
	 */
	private static CalcGrade toCalcGrade(Evaluation evaluation, Grade grade) {
		GradeStatus status = status(grade);
		return new CalcGrade(status, grade == null ? null : grade.getScore(), maxScore(grade),
				evaluation.getCoefficient(), NewGradePolicy.isPublished(status)
						? grade.getFirstSeenAt().atZone(TimeConfig.PARIS_ZONE).toLocalDate() : null);
	}

	private static GradeStatus status(Grade grade) {
		return grade == null ? GradeStatus.ATT : grade.getStatus();
	}

	private static BigDecimal maxScore(Grade grade) {
		return grade == null ? BigDecimal.valueOf(20) : grade.getMaxScore();
	}

}
