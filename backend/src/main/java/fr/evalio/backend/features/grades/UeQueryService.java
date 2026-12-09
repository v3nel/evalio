package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.features.catalog.Evaluation;
import fr.evalio.backend.features.catalog.Module;
import fr.evalio.backend.features.catalog.ModuleUeCoefficient;
import fr.evalio.backend.features.catalog.ModuleUeCoefficientRepository;
import fr.evalio.backend.features.catalog.SemesterQueryService;
import fr.evalio.backend.features.catalog.Ue;
import fr.evalio.backend.features.catalog.UeRepository;
import fr.evalio.backend.features.grades.calc.CalcGrade;
import fr.evalio.backend.features.grades.calc.FormulaFormatter;
import fr.evalio.backend.features.grades.calc.GradeCalculator;
import fr.evalio.backend.features.grades.calc.WeightedModule;
import fr.evalio.backend.features.grades.dto.UeContributionDto;
import fr.evalio.backend.features.grades.dto.UeDetailDto;
import fr.evalio.backend.features.grades.dto.UeModuleDto;
import fr.evalio.backend.features.grades.dto.UeSummaryDto;
import fr.evalio.backend.features.grades.dto.UpcomingEvaluationDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liste et détail des UE d'un étudiant ({@code GET /api/me/ues}). Les règles de calcul sont celles de
 * {@link GradeCalculator} (voir {@code docs/calcul-moyennes.md}) ; ce service charge les données et assemble les DTO.
 *
 * <ul>
 * <li><strong>Moyenne d'une UE</strong> : toujours la moyenne officielle ScoDoc ({@code scope = UE}), {@code null} si
 * absente ; elle n'est jamais recalculée localement (elle dépend des poids par UE).</li>
 * <li><strong>Modules d'une UE</strong> : ceux qui ont une ligne {@code module_ue_coefficient} pour cette UE, avec leur
 * coefficient <em>dans cette UE</em>. Un module de coefficient 0 reste listé mais ne pèse pas : il n'est ni compté
 * dans l'état « UE complète », ni proposé dans les évaluations à venir.</li>
 * <li><strong>Statut</strong> : {@link GradeCalculator#ueStatus} ; l'UE est « complète » quand plus aucune évaluation
 * de ses modules n'est en attente (note {@code ATT} ou pas encore de note).</li>
 * <li><strong>À venir</strong> : évaluations des modules de l'UE sans note ou {@code ATT}, datées d'aujourd'hui
 * ({@code LocalDate.now(clock)}, fuseau de Paris) ou plus tard. Une évaluation <em>sans date est exclue</em> : on ne
 * peut pas dire qu'elle est à venir, et {@code UpcomingEvaluation.date} n'est pas nullable dans {@code types.ts}.
 * Ordre : date croissante, puis code du module, puis intitulé.</li>
 * </ul>
 *
 * <p>
 * Pas de N+1 : la liste fait 6 requêtes au plus (compte, semestre, UE, coefficients, évaluations et notes, moyennes
 * d'UE), le détail 8 au plus (compte, UE, modules de l'UE, contributions du semestre, évaluations et notes, moyennes de
 * modules, moyenne d'UE, moyennes de modules dans l'UE), quel que soit le nombre de modules ou d'évaluations.
 *
 * <p>
 * Réutilisation (issues 23 et 24) : {@link #list(UUID, UUID)} donne les {@code UeSummaryDto} ; le tableau de bord
 * passe par {@link #overview}, le même chargement, pour en tirer aussi l'évolution sans requête de plus.
 */
@Service
@Transactional(readOnly = true)
public class UeQueryService {

	private final SemesterQueryService semesters;

	private final UeRepository ues;

	private final ModuleUeCoefficientRepository coefficients;

	private final GradeRepository grades;

	private final OfficialAverageRepository averages;

	private final GradeCalculator calculator;

	private final FormulaFormatter formatter = new FormulaFormatter();

	private final Clock clock;

	public UeQueryService(SemesterQueryService semesters, UeRepository ues,
			ModuleUeCoefficientRepository coefficients, GradeRepository grades, OfficialAverageRepository averages,
			GradeCalculator calculator, Clock clock) {
		this.semesters = semesters;
		this.ues = ues;
		this.coefficients = coefficients;
		this.grades = grades;
		this.averages = averages;
		this.calculator = calculator;
		this.clock = clock;
	}

	/**
	 * UE d'un semestre de l'étudiant, dans l'ordre du programme, avec moyenne officielle et statut.
	 *
	 * @throws NotFoundException 404 si le semestre n'existe pas ou si l'étudiant n'y est pas inscrit
	 */
	public List<UeSummaryDto> list(UUID semesterId, UUID studentId) {
		semesters.requireEnrolled(semesterId, studentId);
		Map<UUID, BigDecimal> official = new HashMap<>();
		averages.findUeAverages(studentId, semesterId).forEach(a -> official.putIfAbsent(a.ueId(), a.value()));
		return overview(semesterId, studentId, official).summaries();
	}

	/**
	 * Cœur de {@link #list(UUID, UUID)}, réutilisé par le tableau de bord (issue 23) pour ne charger les UE, les
	 * coefficients, les évaluations et les notes qu'<strong>une seule fois</strong> : il renvoie en plus les modules
	 * pondérés (pour le rejeu de l'évolution) construits à partir des mêmes lignes, sans requête supplémentaire.
	 *
	 * <p>
	 * Ne vérifie pas l'inscription par un {@code requireEnrolled} : l'appelant l'a déjà fait (une UE n'est quand
	 * même renvoyée que si l'étudiant est inscrit à son semestre, voir {@code UeRepository#findBySemesterForStudent}).
	 *
	 * @param officialByUe moyennes officielles d'UE ({@code scope = UE}) de l'étudiant, par id d'UE
	 */
	public UeOverview overview(UUID semesterId, UUID studentId, Map<UUID, BigDecimal> officialByUe) {
		List<Ue> semesterUes = ues.findBySemesterForStudent(semesterId, studentId);
		if (semesterUes.isEmpty()) {
			return new UeOverview(List.of(), List.of());
		}
		// Modules qui pèsent dans chaque UE (coefficient > 0), et poids total de chaque module (somme de ses
		// coefficients dans les UE) pour la moyenne générale de l'évolution.
		Map<UUID, Set<UUID>> weightedModulesByUe = new HashMap<>();
		Map<UUID, BigDecimal> moduleWeights = new LinkedHashMap<>();
		for (ModuleUeCoefficient row : coefficients.findBySemesterWithUe(semesterId)) {
			if (row.getCoefficient().signum() > 0) {
				weightedModulesByUe.computeIfAbsent(row.getId().ueId(), id -> new HashSet<>()).add(row.getId().moduleId());
				moduleWeights.merge(row.getId().moduleId(), row.getCoefficient(), BigDecimal::add);
			}
		}
		Map<UUID, List<EvaluationWithGrade>> rowsByModule = evaluationsByModule(studentId, moduleWeights.keySet());
		List<UeSummaryDto> summaries = semesterUes.stream().map(ue -> {
			List<CalcGrade> ueGrades = weightedModulesByUe.getOrDefault(ue.getId(), Set.of())
				.stream()
				.flatMap(moduleId -> rowsByModule.getOrDefault(moduleId, List.of()).stream())
				.map(row -> ModuleQueryService.toCalcGrade(row.evaluation(), row.grade()))
				.toList();
			return summary(ue, officialByUe.get(ue.getId()), calculator.complete(ueGrades));
		}).toList();
		List<WeightedModule> weighted = moduleWeights.entrySet()
			.stream()
			.map(entry -> new WeightedModule(entry.getValue(),
					rowsByModule.getOrDefault(entry.getKey(), List.of())
						.stream()
						.map(row -> ModuleQueryService.toCalcGrade(row.evaluation(), row.grade()))
						.toList()))
			.toList();
		return new UeOverview(summaries, weighted);
	}

	/**
	 * Les UE d'un semestre et, pour la moyenne générale, les modules pondérés avec leurs notes.
	 *
	 * @param summaries ce que renvoie {@link #list(UUID, UUID)}
	 * @param weightedModules modules de coefficient &gt; 0 dans au moins une UE, pondérés par la somme de leurs
	 * coefficients dans les UE, avec toutes leurs évaluations (entrée de {@code GradeCalculator#evolution})
	 */
	public record UeOverview(List<UeSummaryDto> summaries, List<WeightedModule> weightedModules) {
	}

	/**
	 * Détail d'une UE : modules avec leur coefficient dans cette UE et leur moyenne dans l'UE, coefficient total,
	 * formule et évaluations à venir.
	 *
	 * @throws NotFoundException 404 si l'UE n'existe pas ou n'appartient pas à un semestre où l'étudiant est inscrit
	 * (même réponse dans les deux cas)
	 */
	public UeDetailDto detail(UUID ueId, UUID studentId) {
		Ue ue = ues.findUeForStudent(ueId, studentId).orElseThrow(() -> new NotFoundException("UE introuvable."));
		UUID semesterId = ue.getSemester().getId();
		List<ModuleUeCoefficient> inUe = coefficients.findByUeWithModule(ueId);
		Map<UUID, List<UeContributionDto>> contributions = ModuleQueryService
			.contributionsByModule(coefficients.findBySemesterWithUe(semesterId));
		Map<UUID, List<EvaluationWithGrade>> rowsByModule = evaluationsByModule(studentId,
				inUe.stream().map(row -> row.getId().moduleId()).toList());
		Map<UUID, BigDecimal> moduleOfficial = new HashMap<>();
		averages.findModuleAverages(studentId, semesterId)
			.forEach(a -> moduleOfficial.putIfAbsent(a.moduleId(), a.value()));
		BigDecimal ueOfficial = averages.findUeAverage(studentId, ueId).map(UeOfficialAverage::value).orElse(null);
		Map<UUID, BigDecimal> inUeOfficial = new HashMap<>();
		averages.findModuleInUeAverages(studentId, ueId).forEach(a -> inUeOfficial.putIfAbsent(a.moduleId(), a.value()));

		LocalDate today = LocalDate.now(clock);
		List<UeModuleDto> modules = new ArrayList<>();
		List<UpcomingEvaluationDto> upcoming = new ArrayList<>();
		List<CalcGrade> weightedGrades = new ArrayList<>();
		BigDecimal totalCoefficient = BigDecimal.ZERO;
		BigDecimal points = BigDecimal.ZERO;
		BigDecimal countedCoefficients = BigDecimal.ZERO;
		for (ModuleUeCoefficient row : inUe) {
			Module module = row.getModule();
			BigDecimal coefficient = row.getCoefficient();
			List<EvaluationWithGrade> rows = rowsByModule.getOrDefault(module.getId(), List.of());
			List<CalcGrade> moduleGrades = rows.stream()
				.map(r -> ModuleQueryService.toCalcGrade(r.evaluation(), r.grade()))
				.toList();
			BigDecimal average = calculator.preferOfficial(moduleOfficial.get(module.getId()),
					calculator.moduleAverage(moduleGrades).average());
			BigDecimal averageInUe = inUeOfficial.get(module.getId());
			modules.add(new UeModuleDto(module.getId(), module.getCode(), module.getTitle(), module.getKind().name(),
					coefficient, average, contributions.getOrDefault(module.getId(), List.of()), averageInUe));

			totalCoefficient = totalCoefficient.add(coefficient);
			// La moyenne de ce module telle qu'ScoDoc l'a utilisée pour l'UE ; à défaut, sa moyenne générale.
			BigDecimal usedAverage = averageInUe != null ? averageInUe : average;
			if (usedAverage != null) {
				points = points.add(usedAverage.multiply(coefficient));
				countedCoefficients = countedCoefficients.add(coefficient);
			}
			if (coefficient.signum() > 0) {
				weightedGrades.addAll(moduleGrades);
				upcoming.addAll(upcomingOf(module, coefficient, rows, average, today));
			}
		}
		upcoming.sort(Comparator.comparing(UpcomingEvaluationDto::date)
			.thenComparing(UpcomingEvaluationDto::moduleCode)
			.thenComparing(UpcomingEvaluationDto::label)
			.thenComparing(UpcomingEvaluationDto::id));

		UeSummaryDto summary = summary(ue, ueOfficial, calculator.complete(weightedGrades));
		return new UeDetailDto(summary.id(), summary.code(), summary.title(), summary.average(), summary.status(),
				summary.ects(), semesterId, modules, totalCoefficient,
				formatter.ueFormula(ueOfficial, points, countedCoefficients), upcoming);
	}

	/** Évaluations sans note (ou {@code ATT}) datées d'aujourd'hui ou plus tard, d'un module de l'UE. */
	private List<UpcomingEvaluationDto> upcomingOf(Module module, BigDecimal ueCoefficient,
			List<EvaluationWithGrade> rows, BigDecimal moduleAverage, LocalDate today) {
		BigDecimal sumOfCoefs = rows.stream()
			.map(row -> row.evaluation().getCoefficient())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		List<UpcomingEvaluationDto> upcoming = new ArrayList<>();
		for (EvaluationWithGrade row : rows) {
			Evaluation evaluation = row.evaluation();
			boolean pending = ModuleQueryService.toCalcGrade(evaluation, row.grade()).status() == GradeStatus.ATT;
			if (!pending || evaluation.getEvalDate() == null || evaluation.getEvalDate().isBefore(today)) {
				continue;
			}
			BigDecimal weight = calculator.weightInModule(evaluation.getCoefficient(), sumOfCoefs);
			upcoming.add(new UpcomingEvaluationDto(evaluation.getId(),
					module.getCode() + " · " + evaluation.getTitle(), evaluation.getEvalDate(), module.getId(),
					module.getCode(), module.getTitle(), module.getKind().name(),
					weight == null ? BigDecimal.ZERO : weight, ueCoefficient, moduleAverage));
		}
		return upcoming;
	}

	/** Évaluations et notes de l'étudiant pour ces modules, groupées par module (une seule requête). */
	private Map<UUID, List<EvaluationWithGrade>> evaluationsByModule(UUID studentId,
			Collection<UUID> moduleIds) {
		Map<UUID, List<EvaluationWithGrade>> byModule = new HashMap<>();
		if (moduleIds.isEmpty()) {
			return byModule;
		}
		for (EvaluationWithGrade row : grades.findEvaluationsWithGradesOfModules(studentId, moduleIds)) {
			byModule.computeIfAbsent(row.evaluation().getModule().getId(), id -> new ArrayList<>()).add(row);
		}
		return byModule;
	}

	private UeSummaryDto summary(Ue ue, BigDecimal official, boolean complete) {
		return new UeSummaryDto(ue.getId(), ue.getCode(), ue.getTitle(), official,
				calculator.ueStatus(official, complete).name(), ue.getEcts() == null ? BigDecimal.ZERO : ue.getEcts());
	}

}
