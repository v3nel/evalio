package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import fr.evalio.backend.features.scodoc.ScoDocException;
import fr.evalio.backend.features.scodoc.ScoDocPermissionException;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Orchestration de la synchronisation : verrou, lecture de la {@link GradesSource}, écritures par
 * {@link SyncWriter}, historique dans {@code sync_run}, métriques.
 *
 * <p>Pas de {@code @Transactional} ici : chaque appel à {@link SyncWriter} passe par le proxy Spring et a sa propre
 * transaction (référentiel d'un semestre, puis un étudiant). Les appels à la source (HTTP pour ScoDoc) sont faits
 * <b>avant</b>, hors transaction. Une erreur sur un étudiant n'annule que cet étudiant : les autres restent à jour
 * et les lectures étudiantes ne sont jamais bloquées longtemps.
 *
 * <p>Deux façons de lancer un run :
 * <ul>
 * <li>{@link #run} : tout d'un coup (job planifié, issue 12) ;</li>
 * <li>{@link #start} puis {@link #execute} : l'appelant récupère l'id du run avant le travail, pour le lancer de
 * façon asynchrone et répondre 202 tout de suite (endpoint admin, issue 26).</li>
 * </ul>
 *
 * <p>RGPD : logs et {@code error_summary} ne contiennent que des ids techniques (etudid, formsemestre) et des types
 * d'exception, jamais un message d'exception quelconque (une erreur SQL peut recopier la ligne : nom, e-mail…).
 */
@Service
public class SyncService {

	/** Un run {@code RUNNING} plus vieux que ça est considéré comme planté (arrêt de l'application en cours de run). */
	static final Duration STALE_RUN_AFTER = Duration.ofMinutes(30);

	/** Nombre maximal d'erreurs détaillées dans {@code error_summary}. */
	static final int MAX_ERROR_ENTRIES = 20;

	/** Clé MDC de l'id du run, posée pendant toute l'exécution (threads des bulletins compris). */
	public static final String MDC_SYNC_RUN_ID = "syncRunId";

	static final String METRIC_DURATION = "evalio.sync.duration";
	static final String METRIC_FAILURES = "evalio.sync.failures";
	static final String METRIC_GRADES_UPSERTED = "evalio.sync.grades.upserted";

	private static final Logger log = LoggerFactory.getLogger(SyncService.class);

	private final GradesSource source;
	private final SyncWriter writer;
	private final SyncRunRecorder recorder;
	private final SyncRunRepository runs;
	private final AcademicYearRepository academicYears;
	private final MeterRegistry registry;
	private final Clock clock;
	private final EvalioProperties properties;
	private final int bulletinThreads;

	/**
	 * @param bulletinThreads bulletins d'un semestre traités en parallèle ({@code evalio.sync.bulletin-threads},
	 *                        4 par défaut : la limite d'appels simultanés du client ScoDoc) ; 1 = séquentiel
	 */
	public SyncService(GradesSource source, SyncWriter writer, SyncRunRecorder recorder, SyncRunRepository runs,
			AcademicYearRepository academicYears, MeterRegistry registry, Clock clock, EvalioProperties properties,
			@Value("${evalio.sync.bulletin-threads:4}") int bulletinThreads) {
		this.source = source;
		this.writer = writer;
		this.recorder = recorder;
		this.runs = runs;
		this.academicYears = academicYears;
		this.registry = registry;
		this.clock = clock;
		this.properties = properties;
		this.bulletinThreads = Math.max(1, bulletinThreads);
	}

	/** Lance une synchronisation complète et attend sa fin. */
	public SyncReport run(SyncTrigger trigger, @Nullable String triggeredBy) {
		return execute(start(trigger, triggeredBy));
	}

	/**
	 * Vrai si une synchronisation tient le verrou (run {@code RUNNING} de moins de {@link #STALE_RUN_AFTER}). Sert à
	 * la purge RGPD (issue 27), qui ne doit pas supprimer des lignes pendant qu'un run écrit.
	 */
	public boolean isRunning() {
		return runs.findFirstByStatusOrderByStartedAtDesc(SyncStatus.RUNNING)
			.filter(run -> run.getStartedAt().isAfter(clock.instant().minus(STALE_RUN_AFTER)))
			.isPresent();
	}

	/**
	 * Prend le verrou et crée le run {@code RUNNING}, sans rien synchroniser.
	 *
	 * @param triggeredBy identifiant pseudonymisé de l'initiateur ({@code system}, id d'un admin) : jamais un nom ni
	 *                    un e-mail
	 * @return l'id du run, à passer à {@link #execute}
	 * @throws ConflictException ({@code SYNC_RUNNING}) si un run de moins de 30 minutes est en cours
	 */
	public UUID start(SyncTrigger trigger, @Nullable String triggeredBy) {
		Optional<SyncRun> running = runs.findFirstByStatusOrderByStartedAtDesc(SyncStatus.RUNNING);
		if (running.isPresent()) {
			SyncRun current = running.get();
			if (current.getStartedAt().isAfter(clock.instant().minus(STALE_RUN_AFTER))) {
				throw ConflictException.syncRunning(
						"Une synchronisation est déjà en cours (run " + current.getId() + ")");
			}
			log.warn("Run de synchronisation {} RUNNING depuis {} : considéré comme interrompu, marqué FAILED",
					current.getId(), current.getStartedAt());
			recorder.markInterrupted(current.getId());
		}
		try {
			UUID runId = recorder.start(trigger, triggeredBy);
			log.info("Synchronisation {} démarrée ({})", runId, trigger);
			return runId;
		}
		catch (DataIntegrityViolationException ex) {
			// course entre deux démarrages : l'index unique partiel sur status = 'RUNNING' a refusé le second
			throw ConflictException.syncRunning("Une synchronisation est déjà en cours");
		}
	}

	/**
	 * Exécute un run créé par {@link #start} : synchronise tous les semestres courants puis enregistre le résultat.
	 * Ne lève pas d'exception pour une erreur de synchronisation : le run est terminé {@code FAILED} et le rapport le
	 * dit. Seule une {@link Error} JVM remonte (le run est quand même terminé {@code FAILED}).
	 */
	public SyncReport execute(UUID runId) {
		MDC.put(MDC_SYNC_RUN_ID, runId.toString());
		long startNanos = System.nanoTime();
		RunTally tally = new RunTally();
		SyncStatus status = SyncStatus.FAILED;
		SyncReport report = null;
		try {
			syncAllSemesters(tally);
			status = tally.finalStatus();
		}
		catch (RuntimeException ex) {
			tally.error("arrêt", ex);
			log.error("Synchronisation interrompue : {}", describe(ex));
		}
		finally {
			report = tally.toReport(runId, status, Duration.ofNanos(System.nanoTime() - startNanos));
			try {
				recorder.finish(report);
			}
			catch (RuntimeException ex) {
				log.error("Fin du run de synchronisation {} non enregistrée : {}", runId, describe(ex));
			}
			recordMetrics(report);
			log.info("Synchronisation {} terminée : {} en {} ms, {} semestre(s) ({} ignoré(s)), {} étudiant(s), "
					+ "{} bulletin(s) dont {} non publié(s), notes : {} écrite(s), {} supprimée(s), {} ignorée(s) ; "
					+ "{} erreur(s)", runId, report.status(), report.duration().toMillis(), report.semesters(),
					report.skippedSemesters(), report.students(), report.bulletins(), report.unpublishedBulletins(),
					report.gradesUpserted(), report.gradesDeleted(), report.gradesSkipped(), report.errors());
			MDC.remove(MDC_SYNC_RUN_ID);
		}
		return report;
	}

	/**
	 * Termine {@code FAILED} un run créé par {@link #start} mais jamais exécuté (ex. lancement asynchrone refusé par
	 * l'exécuteur) : libère le verrou au lieu de bloquer les synchronisations pendant 30 minutes.
	 *
	 * @param cause seul son type est enregistré, jamais son message
	 */
	public void abandon(UUID runId, Throwable cause) {
		log.warn("Synchronisation {} abandonnée avant son exécution : {}", runId, describe(cause));
		recorder.finish(new SyncReport(runId, SyncStatus.FAILED, Duration.ZERO, 0, 0, 0, 0, 0, 0, 0, 0, 1,
				"Run non lancé : " + cause.getClass().getSimpleName()));
	}

	private void syncAllSemesters(RunTally tally) {
		LocalDate today = LocalDate.now(clock);
		for (SourceSemester semester : source.currentSemesters()) {
			syncSemester(semester, today, tally);
		}
	}

	private void syncSemester(SourceSemester semester, LocalDate today, RunTally tally) {
		SemesterCatalog catalog;
		List<SourceStudent> students;
		try {
			AcademicYearDates year =
					AcademicYearDates.of(semester.academicYear(), properties.retention().purgeDate());
			// Date calculée depuis le libellé (année déjà purgée : sa ligne n'existe plus) OU date stockée dans
			// academic_year (année à purger, mais pas encore purgée : le job passe à 3 h). Dans les deux cas, plus
			// rien ne doit y être écrit : la purge supprimerait aussitôt ce que la sync viendrait d'importer.
			if (year.isPurged(today) || academicYears.existsByLabelAndPurgeOnLessThanEqual(year.label(), today)) {
				// RGPD (issue 27) : une année purgée ne doit jamais être réimportée
				log.info("Formsemestre {} ignoré : année {} purgée le {}", semester.externalId(), year.label(),
						year.purgeOn());
				tally.skippedSemesters.incrementAndGet();
				return;
			}
			SourceProgramme programme = source.programme(semester); // HTTP, hors transaction
			catalog = writer.upsertCatalog(semester, programme);
			students = source.students(semester); // HTTP, hors transaction
		}
		catch (ScoDocPermissionException ex) {
			throw ex;
		}
		catch (RuntimeException ex) {
			tally.error("formsemestre " + semester.externalId(), ex);
			log.warn("Formsemestre {} en échec : {}", semester.externalId(), describe(ex));
			return;
		}
		tally.semesters.incrementAndGet();
		syncBulletins(semester, catalog, students, tally);
	}

	/**
	 * Bulletins d'un semestre, en parallèle sur {@link #bulletinThreads} threads au plus. Sans risque : chaque
	 * bulletin a sa transaction et ne touche que les lignes de son étudiant (un étudiant n'apparaît qu'une fois par
	 * semestre, et les semestres sont traités l'un après l'autre).
	 */
	private void syncBulletins(SourceSemester semester, SemesterCatalog catalog, List<SourceStudent> students,
			RunTally tally) {
		AtomicReference<RuntimeException> fatal = new AtomicReference<>();
		if (bulletinThreads == 1 || students.size() <= 1) {
			for (SourceStudent student : students) {
				syncBulletin(semester, catalog, student, tally, fatal);
			}
		}
		else {
			Map<String, String> mdc = MDC.getCopyOfContextMap();
			try (ExecutorService pool = Executors.newFixedThreadPool(Math.min(bulletinThreads, students.size()),
					Thread.ofPlatform().name("sync-bulletin-", 1).factory())) {
				for (SourceStudent student : students) {
					pool.execute(() -> {
						if (mdc != null) {
							MDC.setContextMap(mdc);
						}
						try {
							syncBulletin(semester, catalog, student, tally, fatal);
						}
						finally {
							MDC.clear();
						}
					});
				}
			} // close() attend la fin de tous les bulletins
			if (Thread.currentThread().isInterrupted()) {
				throw new IllegalStateException("Synchronisation interrompue");
			}
		}
		if (fatal.get() != null) {
			throw fatal.get();
		}
	}

	private void syncBulletin(SourceSemester semester, SemesterCatalog catalog, SourceStudent student,
			RunTally tally, AtomicReference<RuntimeException> fatal) {
		if (fatal.get() != null) {
			return; // arrêt demandé : inutile d'insister
		}
		try {
			SourceBulletin bulletin = source.bulletin(semester, student); // HTTP, hors transaction
			BulletinWriteResult result = writer.upsertStudentBulletin(catalog, student, bulletin);
			tally.bulletinWritten(student.externalId(), result);
		}
		catch (ScoDocPermissionException ex) {
			fatal.compareAndSet(null, ex);
		}
		catch (RuntimeException ex) {
			tally.error("etudid " + student.externalId() + " (formsemestre " + semester.externalId() + ")", ex);
			log.warn("Bulletin en échec : etudid {} (formsemestre {}) : {}", student.externalId(),
					semester.externalId(), describe(ex));
		}
	}

	private void recordMetrics(SyncReport report) {
		Timer.builder(METRIC_DURATION)
			.description("Durée des synchronisations ScoDoc")
			.tag("status", report.status().name())
			.register(registry)
			.record(report.duration());
		Counter.builder(METRIC_FAILURES)
			.description("Erreurs de synchronisation (semestre, bulletin ou arrêt du run)")
			.register(registry)
			.increment(report.errors());
		Counter.builder(METRIC_GRADES_UPSERTED)
			.description("Notes insérées ou modifiées par la synchronisation")
			.register(registry)
			.increment(report.gradesUpserted());
	}

	/**
	 * Description d'une exception sans donnée personnelle : son type, plus le message pour une
	 * {@link ScoDocException} (garanti sans donnée personnelle par le client ScoDoc).
	 */
	static String describe(Throwable ex) {
		String type = ex.getClass().getSimpleName();
		return (ex instanceof ScoDocException && ex.getMessage() != null) ? type + " (" + ex.getMessage() + ")" : type;
	}

	/** Compteurs d'un run, partagés entre les threads des bulletins. */
	private static final class RunTally {

		final AtomicInteger semesters = new AtomicInteger();
		final AtomicInteger skippedSemesters = new AtomicInteger();
		final Set<Long> students = ConcurrentHashMap.newKeySet();
		final AtomicInteger bulletins = new AtomicInteger();
		final AtomicInteger unpublished = new AtomicInteger();
		final AtomicInteger gradesUpserted = new AtomicInteger();
		final AtomicInteger gradesDeleted = new AtomicInteger();
		final AtomicInteger gradesSkipped = new AtomicInteger();
		final AtomicInteger errors = new AtomicInteger();
		private final List<String> errorEntries = new ArrayList<>();

		void bulletinWritten(long etudid, BulletinWriteResult result) {
			students.add(etudid);
			bulletins.incrementAndGet();
			if (!result.published()) {
				unpublished.incrementAndGet();
			}
			gradesUpserted.addAndGet(result.gradesUpserted());
			gradesDeleted.addAndGet(result.gradesDeleted());
			gradesSkipped.addAndGet(result.gradesSkipped());
		}

		/** @param context ids techniques seulement (« etudid 123 (formsemestre 45) ») */
		synchronized void error(String context, Throwable ex) {
			errors.incrementAndGet();
			errorEntries.add(context + " : " + ex.getClass().getSimpleName());
		}

		/** SUCCESS sans erreur ; PARTIAL avec des erreurs mais au moins un bulletin écrit ; FAILED sinon. */
		SyncStatus finalStatus() {
			if (errors.get() == 0) {
				return SyncStatus.SUCCESS;
			}
			return (bulletins.get() > 0) ? SyncStatus.PARTIAL : SyncStatus.FAILED;
		}

		synchronized @Nullable String errorSummary() {
			if (errorEntries.isEmpty()) {
				return null;
			}
			List<String> shown = errorEntries.subList(0, Math.min(errorEntries.size(), MAX_ERROR_ENTRIES));
			String summary = String.join(" ; ", shown);
			int hidden = errorEntries.size() - shown.size();
			return (hidden > 0) ? summary + " ; … et " + hidden + " autre(s)" : summary;
		}

		SyncReport toReport(UUID runId, SyncStatus status, Duration duration) {
			return new SyncReport(runId, status, duration, semesters.get(), skippedSemesters.get(), students.size(),
					bulletins.get(), unpublished.get(), gradesUpserted.get(), gradesDeleted.get(), gradesSkipped.get(),
					errors.get(), errorSummary());
		}

	}

}
