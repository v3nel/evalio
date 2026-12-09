package fr.evalio.backend.features.retention;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.common.audit.AuditLogger;
import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.error.NotFoundException;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.AcademicYear;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import fr.evalio.backend.features.sync.SyncService;
import fr.evalio.backend.features.user.AppUserRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Purge RGPD annuelle (issue 27) : à la date {@code academic_year.purge_on} (20 août), toute la donnée de l'année
 * universitaire est supprimée, comptes, préférences et journaux compris. Durée de conservation : un an.
 * Voir {@code docs/rgpd/politique-retention.md}.
 *
 * <p>
 * Ce qui est supprimé pour l'année {@code Y} (date de purge {@code P}) :
 * <ul>
 * <li>l'année, ses semestres, UE, modules, évaluations, poids et coefficients, ses étudiants, leurs inscriptions,
 * notes et moyennes : un seul {@code delete} sur {@code academic_year}, la cascade SQL fait le reste
 * ({@link RetentionRepository}) ;</li>
 * <li>les comptes liés à ces étudiants, avec leurs préférences (même cascade) ;</li>
 * <li>les comptes <b>sans</b> étudiant (admins, comptes jamais rattachés) dont la dernière connexion précède
 * {@code P - 1 an} : inactifs depuis plus d'un an. Un admin qui se connecte au moins une fois par an garde son
 * compte ; sinon il est recréé à sa prochaine connexion (son rôle vient de la configuration, rien n'est perdu) ;</li>
 * <li>les {@code sync_run} et {@code audit_log} antérieurs à {@code P} (00 h 00, heure de Paris).</li>
 * </ul>
 *
 * <p>
 * Le calendrier (dates de purge, « aujourd'hui ») vient de la ligne {@code academic_year} et de l'{@link Clock}
 * injectée, jamais de l'horloge système : la purge est testable à une date précise.
 */
@Service
public class RetentionService {

	private static final Logger log = LoggerFactory.getLogger(RetentionService.class);

	/** Origine d'une purge sans administrateur (le job planifié), enregistrée dans {@code audit_log.details}. */
	static final String ORIGIN_SCHEDULED = "SCHEDULED";

	static final String ORIGIN_MANUAL = "MANUAL";

	private final AcademicYearRepository academicYears;

	private final RetentionRepository retention;

	private final AppUserRepository users;

	private final SyncService syncService;

	private final AuditLogger audit;

	private final Clock clock;

	private final TransactionTemplate transactions;

	public RetentionService(AcademicYearRepository academicYears, RetentionRepository retention,
			AppUserRepository users, SyncService syncService, AuditLogger audit, Clock clock,
			PlatformTransactionManager transactionManager) {
		this.academicYears = academicYears;
		this.retention = retention;
		this.users = users;
		this.syncService = syncService;
		this.audit = audit;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
	}

	/**
	 * Purge (ou, en {@code dryRun}, compte seulement) une année universitaire, dans <b>une seule transaction</b> : tout
	 * ou rien.
	 *
	 * @param actorUserId {@code app_user.id} de l'admin qui la demande, {@code null} pour le job planifié
	 * @return les compteurs par table : lignes supprimées, ou qui le seraient en dry-run
	 * @throws NotFoundException si l'année n'existe pas (inconnue, ou déjà purgée : sa ligne n'existe plus)
	 * @throws ConflictException si la date de purge n'est pas atteinte (année pas encore close), ou si une
	 * synchronisation tient le verrou (purge réelle seulement, {@code SYNC_RUNNING})
	 */
	@Transactional
	public PurgeReport purge(String academicYearLabel, boolean dryRun, @Nullable UUID actorUserId) {
		return doPurge(academicYearLabel, dryRun, actorUserId);
	}

	/**
	 * Purge toute année dont {@code purge_on <= aujourd'hui} (job planifié). Idempotent : une année purgée n'existe
	 * plus, un second appel ne trouve rien à faire.
	 *
	 * <p>
	 * <b>Une transaction par année</b>, via un {@link TransactionTemplate} : appeler {@link #purge} depuis cette
	 * classe ({@code this.purge}) contournerait le proxy et son {@code @Transactional}. Une année en échec est
	 * annulée seule ; les autres sont quand même purgées, puis la première erreur est relancée.
	 *
	 * @throws ConflictException ({@code SYNC_RUNNING}) si une synchronisation est en cours : rien n'est purgé, le job
	 * reprendra à son prochain passage
	 */
	public List<PurgeReport> purgeAllDue() {
		List<String> due = academicYears.findLabelsDue(LocalDate.now(clock));
		if (due.isEmpty()) {
			return List.of();
		}
		if (syncService.isRunning()) {
			throw syncRunning();
		}
		List<PurgeReport> reports = new ArrayList<>();
		RuntimeException firstFailure = null;
		for (String label : due) {
			try {
				reports.add(transactions.execute(status -> doPurge(label, false, null)));
			}
			catch (RuntimeException ex) {
				// type seulement : le message d'une erreur SQL peut recopier une ligne
				log.error("Purge de l'année {} en échec, annulée : {}", label, ex.getClass().getSimpleName());
				if (firstFailure == null) {
					firstFailure = ex;
				}
			}
		}
		if (firstFailure != null) {
			throw firstFailure;
		}
		return reports;
	}

	private PurgeReport doPurge(String label, boolean dryRun, @Nullable UUID actorUserId) {
		// Verrou sur la ligne : deux purges de la même année en parallèle (double clic) s'attendent ; la seconde
		// ne trouve plus l'année et reçoit 404.
		AcademicYear year = academicYears.findByLabelForUpdate(label)
			.orElseThrow(() -> new NotFoundException("Année universitaire introuvable"));
		LocalDate today = LocalDate.now(clock);
		if (year.getPurgeOn().isAfter(today)) {
			throw new ConflictException("Année universitaire pas encore close : purge possible à partir du "
					+ year.getPurgeOn());
		}
		if (!dryRun && syncService.isRunning()) {
			throw syncRunning();
		}

		OffsetDateTime logsBefore = startOfDay(year.getPurgeOn());
		OffsetDateTime inactiveBefore = startOfDay(year.getPurgeOn().minusYears(1));
		// Comptage AVANT la suppression : ensuite les lignes n'existent plus, et une cascade ne dit pas combien elle
		// a supprimé.
		Map<String, Long> counts = retention.count(year.getId(), logsBefore, inactiveBefore);

		if (!dryRun) {
			if (retention.deleteAcademicYear(year.getId()) != 1) {
				throw new IllegalStateException("Suppression de l'année universitaire inattendue");
			}
			// Hors cascade. Leurs compteurs sont ceux de la suppression elle-même (un compte inactif qui se
			// connecte entre le comptage et la suppression ne doit pas être compté).
			counts.put(RetentionRepository.APP_USER_UNLINKED,
					(long) retention.deleteInactiveUnlinkedUsers(inactiveBefore));
			counts.put("sync_run", (long) retention.deleteSyncRunsBefore(logsBefore));
			counts.put("audit_log", (long) retention.deleteAuditLogBefore(logsBefore));
		}

		PurgeReport report = new PurgeReport(label, dryRun, counts);
		// L'admin peut avoir été supprimé par sa propre purge (compte lié à un étudiant de l'année) : sans acteur,
		// l'insertion violerait la clé étrangère.
		UUID actor = (actorUserId != null && users.existsById(actorUserId)) ? actorUserId : null;
		audit.record(actor, AuditLogger.PURGE, AuditLogger.academicYearTarget(label),
				Map.of("dryRun", dryRun, "origin", (actorUserId != null) ? ORIGIN_MANUAL : ORIGIN_SCHEDULED,
						"deleted", report.deleted()));
		log.info("Purge RGPD de l'année {} ({}) : {} ligne(s) {} {}", label, dryRun ? "dry-run" : "réelle",
				report.total(), dryRun ? "à supprimer" : "supprimée(s)", report.deleted());
		return report;
	}

	private static OffsetDateTime startOfDay(LocalDate date) {
		return date.atStartOfDay(TimeConfig.PARIS_ZONE).toOffsetDateTime();
	}

	private static ConflictException syncRunning() {
		return ConflictException.syncRunning("Une synchronisation est en cours : purge reportée");
	}

}
