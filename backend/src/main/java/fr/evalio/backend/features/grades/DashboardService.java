package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.Evaluation;
import fr.evalio.backend.features.catalog.SemesterQueryService;
import fr.evalio.backend.features.catalog.dto.SemesterDto;
import fr.evalio.backend.features.grades.UeQueryService.UeOverview;
import fr.evalio.backend.features.grades.calc.Attention;
import fr.evalio.backend.features.grades.calc.GradeCalculator;
import fr.evalio.backend.features.grades.calc.UeAverage;
import fr.evalio.backend.features.grades.dto.DashboardDto;
import fr.evalio.backend.features.grades.dto.GradeDto;
import fr.evalio.backend.features.grades.dto.RecentGradeDto;
import fr.evalio.backend.features.grades.dto.UeSummaryDto;
import fr.evalio.backend.features.sync.SyncRun;
import fr.evalio.backend.features.sync.SyncRunRepository;
import fr.evalio.backend.features.sync.SyncStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tableau de bord de l'étudiant ({@code GET /api/me/dashboard}) : compose les services existants sans dupliquer leur
 * logique, en quelques requêtes quel que soit le nombre d'UE, de modules ou d'évaluations (pas de N+1).
 *
 * <ul>
 * <li><strong>Semestre</strong> : {@link SemesterQueryService#requireEnrolledDto} (404 si ce n'est pas un semestre
 * de l'étudiant) ;</li>
 * <li><strong>UE</strong> : {@link UeQueryService#overview}, le même chargement que {@code UeQueryService#list}, dont
 * on tire aussi les modules pondérés de l'évolution sans requête de plus ; moyennes officielles du semestre et des UE
 * lues en une seule requête ;</li>
 * <li><strong>Moyenne générale</strong> : officielle ScoDoc ({@code scope = SEMESTER}), {@code null} sinon, jamais
 * recalculée ;</li>
 * <li><strong>Alerte et évolution</strong> : {@link GradeCalculator#attention} et {@link GradeCalculator#evolution} ;</li>
 * <li><strong>Notes récentes</strong> : les {@value #RECENT_GRADES} dernières par {@code first_seen_at}, {@code isNew}
 * selon {@link NewGradePolicy} ;</li>
 * <li><strong>{@code lastSyncAt}</strong> : {@code finished_at} du dernier run {@code SUCCESS} ou {@code PARTIAL}.</li>
 * </ul>
 *
 * <p>
 * Neuf requêtes SQL au plus (mesurées par {@code DashboardIT}) : compte, semestres de l'étudiant, dernier run,
 * connexion précédente, UE, coefficients, évaluations et notes, moyennes officielles, notes récentes ; les quatre
 * premières suffisent pour répondre {@code 304} (voir {@link Revision}).
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

	/** Nombre de notes dans {@code recentGrades}. */
	public static final int RECENT_GRADES = 10;

	/** Valeur de {@code source} : la seule source de notes de {@code types.ts}. */
	public static final String SOURCE = "SCODOC";

	/**
	 * Runs qui comptent pour « dernière mise à jour » : un run partiel a quand même écrit des notes. Partagé avec
	 * l'export RGPD ({@code ExportService}) pour que {@code lastSyncAt} ait le même sens partout.
	 */
	public static final List<SyncStatus> USABLE_RUNS = List.of(SyncStatus.SUCCESS, SyncStatus.PARTIAL);

	/** À changer avec la forme de la réponse : invalide les ETag déjà détenus par les navigateurs. */
	private static final String ETAG_FORMAT = "dashboard-v1";

	private final SemesterQueryService semesters;

	private final UeQueryService ues;

	private final GradeCalculator calculator;

	private final GradeRepository grades;

	private final OfficialAverageRepository averages;

	private final SyncRunRepository syncRuns;

	private final NewGradePolicy newGrades;

	private final Clock clock;

	public DashboardService(SemesterQueryService semesters, UeQueryService ues, GradeCalculator calculator,
			GradeRepository grades, OfficialAverageRepository averages, SyncRunRepository syncRuns,
			NewGradePolicy newGrades, Clock clock) {
		this.semesters = semesters;
		this.ues = ues;
		this.calculator = calculator;
		this.grades = grades;
		this.averages = averages;
		this.syncRuns = syncRuns;
		this.newGrades = newGrades;
		this.clock = clock;
	}

	/**
	 * Ce qui, avec l'étudiant et le semestre, détermine le contenu du tableau de bord : quatre requêtes seulement
	 * (compte compris), avant de charger les notes. Sert à l'{@code ETag} puis à {@link #dashboard(Revision, UUID)}.
	 *
	 * @throws NotFoundException 404 si le semestre n'existe pas ou si l'étudiant n'y est pas inscrit
	 */
	public Revision revision(UUID semesterId, UUID studentId) {
		SemesterDto semester = semesters.requireEnrolledDto(semesterId, studentId);
		Instant lastSyncAt = syncRuns.findFirstByStatusInOrderByFinishedAtDesc(USABLE_RUNS)
			.map(SyncRun::getFinishedAt)
			.orElse(null);
		Instant previousLoginAt = newGrades.previousLogin(studentId).orElse(null);
		return new Revision(semester, lastSyncAt, previousLoginAt, newGrades.since(previousLoginAt),
				LocalDate.now(clock));
	}

	/** Le tableau de bord complet ; {@link #revision} puis {@link #dashboard(Revision, UUID)}. */
	public DashboardDto dashboard(UUID semesterId, UUID studentId) {
		return dashboard(revision(semesterId, studentId), studentId);
	}

	/**
	 * Le tableau de bord pour une {@link Revision} déjà lue (évite de relire semestre, dernier run et connexion
	 * précédente quand l'appelant a déjà fait le test d'{@code ETag}).
	 */
	public DashboardDto dashboard(Revision revision, UUID studentId) {
		UUID semesterId = revision.semester().id();
		BigDecimal overallAverage = null;
		Map<UUID, BigDecimal> officialByUe = new HashMap<>();
		for (UeOfficialAverage average : averages.findSemesterAndUeAverages(studentId, semesterId)) {
			if (average.ueId() == null) {
				overallAverage = average.value();
			}
			else {
				officialByUe.putIfAbsent(average.ueId(), average.value());
			}
		}
		UeOverview overview = ues.overview(semesterId, studentId, officialByUe);
		List<UeSummaryDto> ueAverages = overview.summaries();
		Attention attention = calculator
			.attention(ueAverages.stream().map(ue -> new UeAverage(ue.id().toString(), ue.code(), ue.average())).toList())
			.orElse(null);
		List<RecentGradeDto> recentGrades = grades
			.findRecentForStudent(studentId, semesterId, PageRequest.of(0, RECENT_GRADES))
			.stream()
			.map(grade -> recentGrade(grade, revision.newSince()))
			.toList();
		return new DashboardDto(revision.semester(), overallAverage, ueAverages, recentGrades, revision.lastSyncAt(),
				SOURCE, calculator.evolution(overview.weightedModules()), attention);
	}

	private static RecentGradeDto recentGrade(Grade grade, Instant newSince) {
		Evaluation evaluation = grade.getEvaluation();
		GradeStatus status = grade.getStatus();
		LocalDate date = evaluation.getEvalDate() != null ? evaluation.getEvalDate()
				: grade.getFirstSeenAt().atZone(TimeConfig.PARIS_ZONE).toLocalDate();
		return new RecentGradeDto(evaluation.getId(), evaluation.getModule().getId(), evaluation.getModule().getCode(),
				evaluation.getModule().getTitle(), evaluation.getTitle(), evaluation.getType().dbValue(), date,
				new GradeDto(status.name(), grade.getScore(), grade.getMaxScore()),
				NewGradePolicy.isNew(status, grade.getFirstSeenAt(), newSince));
	}

	/**
	 * L'état dont dépend le tableau de bord d'un étudiant pour un semestre.
	 *
	 * @param semester le semestre (déjà vérifié : l'étudiant y est inscrit)
	 * @param lastSyncAt fin de la dernière synchronisation réussie ({@code null} si aucune)
	 * @param previousLoginAt connexion précédente de l'étudiant ({@code null} à la première connexion)
	 * @param newSince instant à partir duquel une note est « nouvelle » ({@link NewGradePolicy#since})
	 * @param today jour de l'horloge (Paris)
	 */
	public record Revision(SemesterDto semester, Instant lastSyncAt, Instant previousLoginAt, Instant newSince,
			LocalDate today) {

		/**
		 * {@code ETag} du tableau de bord : empreinte SHA-256 de ce qui peut changer la réponse. Dérivé de
		 * {@code lastSyncAt} (les notes, moyennes et UE ne changent que par une synchronisation) plus ce qui varie sans
		 * synchronisation : l'étudiant et le semestre (une même URL ne doit pas valider le tableau de bord d'un autre
		 * compte), {@code isCurrent} (le jour change) et les notes « nouvelles » (une nouvelle connexion remet les
		 * badges à zéro ; à la première connexion la fenêtre de 7 jours glisse, on la suit au jour près).
		 * L'empreinte ne contient aucune donnée lisible.
		 */
		public String etag(UUID studentId) {
			String key = String.join("|", ETAG_FORMAT, studentId.toString(), semester.id().toString(),
					String.valueOf(lastSyncAt), String.valueOf(semester.isCurrent()),
					previousLoginAt != null ? "login:" + previousLoginAt : "first:" + today);
			try {
				byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
				return HexFormat.of().formatHex(digest, 0, 16);
			}
			catch (NoSuchAlgorithmException e) {
				throw new IllegalStateException("SHA-256 est garanti par toute JVM", e);
			}
		}

	}

}
