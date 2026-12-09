package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.config.MonitoringProperties;
import fr.evalio.backend.config.TimeConfig;
import fr.evalio.backend.features.catalog.AcademicYearRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Fraîcheur de la synchro, avec le cron de production (toutes les 30 min, 7 h-21 h 30, lundi-samedi, heure de Paris),
 * un {@link Clock} fixe et un dépôt de runs en mémoire. Rappel du calendrier de décembre 2026 : lundi 7, mardi 8,
 * samedi 5, dimanche 6.
 */
class SyncFreshnessHealthIndicatorTest {

	private static final String PROD_CRON = "0 */30 7-21 * * MON-SAT";

	private static final Duration MAX_AGE = Duration.ofHours(3);

	private final AcademicYearRepository academicYears = mock(AcademicYearRepository.class);

	// ---- Les quatre cas de l'énoncé ----

	@Test
	void upWhenLastSuccessIsRecent() {
		Health health = health("2026-12-08T14:00", run(SyncStatus.SUCCESS, "2026-12-08T13:30"));

		assertThat(health.getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void downWhenNoSuccessSince3hOnWeekday() {
		Health health = health("2026-12-08T14:00", run(SyncStatus.SUCCESS, "2026-12-08T10:30"));

		assertThat(health.getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void upAtNightEvenIfOld() {
		SyncRun lastSuccess = run(SyncStatus.SUCCESS, "2026-12-07T21:31");

		assertThat(health("2026-12-08T03:00", lastSuccess).getStatus()).isEqualTo(Status.UP);
		assertThat(health("2026-12-08T06:59", lastSuccess).getStatus()).isEqualTo(Status.UP);
		// le soir, après le dernier déclenchement (21 h 30)
		assertThat(health("2026-12-07T23:45", run(SyncStatus.SUCCESS, "2026-12-07T15:00")).getStatus())
			.isEqualTo(Status.UP);
	}

	@Test
	void downWhenNeverSynced() {
		assertThat(health("2026-12-08T14:00").getStatus()).isEqualTo(Status.DOWN);
	}

	// ---- Limites ----

	@Test
	void upWhenLastSuccessIsExactlyMaxAgeOld() {
		assertThat(health("2026-12-08T14:00", run(SyncStatus.SUCCESS, "2026-12-08T11:00")).getStatus())
			.isEqualTo(Status.UP);
		assertThat(health("2026-12-08T14:00:01", run(SyncStatus.SUCCESS, "2026-12-08T11:00")).getStatus())
			.isEqualTo(Status.DOWN);
	}

	@Test
	void upOnSundayEvenIfOldAndNeverSynced() {
		assertThat(health("2026-12-06T14:00", run(SyncStatus.SUCCESS, "2026-12-04T15:00")).getStatus())
			.isEqualTo(Status.UP);
		assertThat(health("2026-12-06T14:00").getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void mondayMorningOnlyAlertsThreeHoursAfterTheFirstTrigger() {
		SyncRun saturdayEvening = run(SyncStatus.SUCCESS, "2026-12-05T21:31");

		// 7 h pile : première échéance de la semaine, la dernière synchro date de samedi soir, c'est normal
		assertThat(health("2026-12-07T07:00:00", saturdayEvening).getStatus()).isEqualTo(Status.UP);
		assertThat(health("2026-12-07T09:59:59", saturdayEvening).getStatus()).isEqualTo(Status.UP);
		// 10 h : 3 h après le déclenchement de 7 h, toujours rien de réussi
		assertThat(health("2026-12-07T10:00:00", saturdayEvening).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void saturdayAlertsDuringTheDayThenFallsSilentAfterTheLastTrigger() {
		SyncRun saturdayNoon = run(SyncStatus.SUCCESS, "2026-12-05T12:00");

		assertThat(health("2026-12-05T20:00", saturdayNoon).getStatus()).isEqualTo(Status.DOWN);
		assertThat(health("2026-12-05T21:45", saturdayNoon).getStatus()).isEqualTo(Status.UP);
	}

	// ---- États des runs ----

	@Test
	void runningRunDoesNotCountAsSuccess() {
		SyncRun oldSuccess = run(SyncStatus.SUCCESS, "2026-12-08T09:00");
		SyncRun running = running("2026-12-08T13:50");

		assertThat(health("2026-12-08T14:00", oldSuccess, running).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void runningRunDoesNotMaskARecentSuccess() {
		SyncRun success = run(SyncStatus.SUCCESS, "2026-12-08T13:30");
		SyncRun running = running("2026-12-08T13:58");

		assertThat(health("2026-12-08T14:00", success, running).getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void lastRunFailedWithOldSuccessIsDown() {
		SyncRun oldSuccess = run(SyncStatus.SUCCESS, "2026-12-08T10:00");
		SyncRun failed = run(SyncStatus.FAILED, "2026-12-08T13:55");

		assertThat(health("2026-12-08T14:00", oldSuccess, failed).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void lastRunFailedWithRecentSuccessStaysUp() {
		// un échec isolé n'alerte pas : l'échéance suivante réessaie, l'alerte vient du retard de 3 h
		SyncRun success = run(SyncStatus.SUCCESS, "2026-12-08T12:30");
		SyncRun failed = run(SyncStatus.FAILED, "2026-12-08T13:55");

		assertThat(health("2026-12-08T14:00", success, failed).getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void onlyFailedRunsIsDown() {
		SyncRun failed = run(SyncStatus.FAILED, "2026-12-08T13:55");

		assertThat(health("2026-12-08T14:00", failed).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void partialRunCountsAsFresh() {
		assertThat(health("2026-12-08T14:00", run(SyncStatus.PARTIAL, "2026-12-08T13:30")).getStatus())
			.isEqualTo(Status.UP);
	}

	// ---- Année universitaire ----

	@Test
	void upOutsideTheAcademicYear() {
		// 20 août 2027 (date de purge) : la sync n'importe plus rien ; vendredi, midi, rien de réussi depuis longtemps
		SyncRun old = run(SyncStatus.SUCCESS, "2027-08-10T10:00");

		assertThat(health("2027-08-19T14:00", old).getStatus()).isEqualTo(Status.DOWN);
		assertThat(health("2027-08-20T14:00", old).getStatus()).isEqualTo(Status.UP);
		assertThat(health("2027-08-27T14:00", old).getStatus()).isEqualTo(Status.UP);
		// 1er septembre 2027 (mercredi) : nouvelle année, la synchro est attendue de nouveau
		assertThat(health("2027-09-01T14:00", old).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void upWhenTheYearIsAlreadyPurgedInDatabase() {
		// purge anticipée (manuelle) : academic_year.purge_on déjà atteinte
		when(academicYears.existsByLabelAndPurgeOnLessThanEqual(anyString(), any())).thenReturn(true);

		assertThat(health("2026-12-08T14:00", run(SyncStatus.SUCCESS, "2026-12-05T10:00")).getStatus())
			.isEqualTo(Status.UP);
	}

	@Test
	void purgeDateComesFromRetentionConfiguration() {
		SyncRun old = run(SyncStatus.SUCCESS, "2027-06-01T10:00");
		EvalioProperties properties = properties(true, PROD_CRON, 6, 15);

		assertThat(indicator("2027-06-16T14:00", properties, MAX_AGE, old).health().getStatus()).isEqualTo(Status.UP);
		assertThat(indicator("2027-06-14T14:00", properties, MAX_AGE, old).health().getStatus()).isEqualTo(Status.DOWN);
	}

	// ---- Planification ----

	@Test
	void upWhenScheduledSyncIsDisabled() {
		EvalioProperties disabled = properties(false, PROD_CRON, 8, 20);
		EvalioProperties dash = properties(true, "-", 8, 20);

		assertThat(indicator("2026-12-08T14:00", disabled, MAX_AGE).health().getStatus()).isEqualTo(Status.UP);
		assertThat(indicator("2026-12-08T14:00", dash, MAX_AGE).health().getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void followsTheConfiguredCronAndMaxAge() {
		// seuil de 1 h : à 14 h, un dernier succès de 12 h 30 est trop vieux
		SyncRun success = run(SyncStatus.SUCCESS, "2026-12-08T12:30");

		assertThat(indicator("2026-12-08T14:00", properties(true, PROD_CRON, 8, 20), Duration.ofHours(1), success)
			.health()
			.getStatus()).isEqualTo(Status.DOWN);
		assertThat(indicator("2026-12-08T14:00", properties(true, PROD_CRON, 8, 20), Duration.ofHours(2), success)
			.health()
			.getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void aCronWithGapsLongerThanMaxAgeNeverAlerts() {
		// un seul déclenchement par jour à 7 h : un trou de 24 h > 3 h, aucune péremption à contrôler
		EvalioProperties daily = properties(true, "0 0 7 * * *", 8, 20);

		assertThat(indicator("2026-12-08T14:00", daily, MAX_AGE).health().getStatus()).isEqualTo(Status.UP);
	}

	// ---- Heure d'été / d'hiver ----

	@Test
	void followsParisTimeAcrossTheSpringDstChange() {
		// dimanche 29 mars 2026 : 2 h -> 3 h. Lundi 30, 7 h CEST = 5 h UTC ; le dernier succès est celui de samedi soir (CET).
		SyncRun saturdayEvening = run(SyncStatus.SUCCESS, "2026-03-28T21:31");

		assertThat(health("2026-03-30T09:59:59", saturdayEvening).getStatus()).isEqualTo(Status.UP);
		assertThat(health("2026-03-30T10:00:00", saturdayEvening).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void followsParisTimeAcrossTheAutumnDstChange() {
		// dimanche 25 octobre 2026 : 3 h -> 2 h. Lundi 26, 7 h CET = 6 h UTC.
		SyncRun saturdayEvening = run(SyncStatus.SUCCESS, "2026-10-24T21:31");

		assertThat(health("2026-10-26T09:59:59", saturdayEvening).getStatus()).isEqualTo(Status.UP);
		assertThat(health("2026-10-26T10:00:00", saturdayEvening).getStatus()).isEqualTo(Status.DOWN);
	}

	@Test
	void spansTheDstChangeWithAnHourlyCron() {
		// cron horaire jour et nuit : la fenêtre de 3 h de 3 h 30 CEST (1 h 30 UTC) remonte avant le changement d'heure
		EvalioProperties hourly = properties(true, "0 0 * * * *", 8, 20);
		Instant now = Instant.parse("2026-03-29T01:30:00Z");

		assertThat(indicator(now, hourly, MAX_AGE, successAt(Instant.parse("2026-03-29T00:50:00Z"))).health().getStatus())
			.isEqualTo(Status.UP);
		// 22 h 20 UTC la veille = 3 h 10 avant maintenant (en durée réelle, pas en heure murale)
		assertThat(indicator(now, hourly, MAX_AGE, successAt(Instant.parse("2026-03-28T22:20:00Z"))).health().getStatus())
			.isEqualTo(Status.DOWN);
	}

	@Test
	void usesTheInjectedClockWhateverItsZone() {
		SyncRun success = run(SyncStatus.SUCCESS, "2026-12-08T10:30");
		SyncFreshnessHealthIndicator utc = indicator(Clock.fixed(paris("2026-12-08T14:00"), ZoneOffset.UTC),
				properties(true, PROD_CRON, 8, 20), MAX_AGE, success);

		assertThat(utc.health().getStatus()).isEqualTo(Status.DOWN);
	}

	// ---- Aucun détail, panne de base ----

	@Test
	void exposesNoDetails() {
		assertThat(health("2026-12-08T14:00").getDetails()).isEmpty();
		assertThat(health("2026-12-08T14:00", run(SyncStatus.SUCCESS, "2026-12-08T13:30")).getDetails()).isEmpty();
	}

	@Test
	void downWithoutDetailsWhenTheDatabaseFails() {
		SyncRunRepository broken = mock(SyncRunRepository.class);
		when(broken.findFirstByStatusInOrderByFinishedAtDesc(any())).thenThrow(new IllegalStateException("secret"));
		SyncFreshnessHealthIndicator indicator = new SyncFreshnessHealthIndicator(broken, academicYears,
				schedule(paris("2026-12-08T14:00"), properties(true, PROD_CRON, 8, 20)),
				properties(true, PROD_CRON, 8, 20), monitoring(MAX_AGE), Clock.fixed(paris("2026-12-08T14:00"), TimeConfig.PARIS_ZONE));

		Health health = indicator.health();

		assertThat(health.getStatus()).isEqualTo(Status.DOWN);
		assertThat(health.getDetails()).isEmpty();
	}

	// ---- Outillage ----

	private Health health(String parisDateTime, SyncRun... runs) {
		return indicator(parisDateTime, properties(true, PROD_CRON, 8, 20), MAX_AGE, runs).health();
	}

	private SyncFreshnessHealthIndicator indicator(String parisDateTime, EvalioProperties properties, Duration maxAge,
			SyncRun... runs) {
		return indicator(paris(parisDateTime), properties, maxAge, runs);
	}

	private SyncFreshnessHealthIndicator indicator(Instant now, EvalioProperties properties, Duration maxAge,
			SyncRun... runs) {
		return indicator(Clock.fixed(now, TimeConfig.PARIS_ZONE), properties, maxAge, runs);
	}

	private SyncFreshnessHealthIndicator indicator(Clock clock, EvalioProperties properties, Duration maxAge,
			SyncRun... runs) {
		return new SyncFreshnessHealthIndicator(inMemory(runs), academicYears, new SyncSchedule(properties, clock),
				properties, monitoring(maxAge), clock);
	}

	private static SyncSchedule schedule(Instant now, EvalioProperties properties) {
		return new SyncSchedule(properties, Clock.fixed(now, TimeConfig.PARIS_ZONE));
	}

	private static MonitoringProperties monitoring(Duration maxAge) {
		return new MonitoringProperties(new MonitoringProperties.SyncFreshness(maxAge));
	}

	/** Dépôt en mémoire : même contrat que {@code findFirstByStatusInOrderByFinishedAtDesc} (runs terminés d'abord). */
	private static SyncRunRepository inMemory(SyncRun... runs) {
		SyncRunRepository repository = mock(SyncRunRepository.class);
		when(repository.findFirstByStatusInOrderByFinishedAtDesc(any())).thenAnswer(invocation -> {
			Collection<?> statuses = invocation.getArgument(0);
			return List.of(runs)
				.stream()
				.filter(run -> statuses.contains(run.getStatus()) && run.getFinishedAt() != null)
				.max(Comparator.comparing(SyncRun::getFinishedAt))
				.map(Optional::of)
				.orElse(Optional.empty());
		});
		return repository;
	}

	private static Instant paris(String localDateTime) {
		String text = localDateTime.length() == 16 ? localDateTime + ":00" : localDateTime;
		return LocalDateTime.parse(text).atZone(TimeConfig.PARIS_ZONE).toInstant();
	}

	/** Run terminé à l'heure de Paris indiquée, démarré 20 s plus tôt. */
	private static SyncRun run(SyncStatus status, String finishedAtParis) {
		return finished(status, paris(finishedAtParis));
	}

	private static SyncRun successAt(Instant finishedAt) {
		return finished(SyncStatus.SUCCESS, finishedAt);
	}

	private static SyncRun finished(SyncStatus status, Instant finishedAt) {
		SyncRun run = SyncRun.start(SyncTrigger.SCHEDULED, "system", finishedAt.minusSeconds(20));
		run.finish(status, finishedAt, 3, 43, status == SyncStatus.SUCCESS ? 0 : 1, null);
		return run;
	}

	private static SyncRun running(String startedAtParis) {
		return SyncRun.start(SyncTrigger.SCHEDULED, "system", paris(startedAtParis));
	}

	private static EvalioProperties properties(boolean enabled, String cron, int purgeMonth, int purgeDay) {
		return new EvalioProperties(
				new EvalioProperties.Cas(false, "http://cas", "http://service", "test-key", Duration.ofSeconds(5),
						new EvalioProperties.Cas.Attributes("supannEtuId", "mail")),
				new EvalioProperties.Scodoc("http://scodoc", "INFO", "", "", Duration.ofSeconds(5),
						Duration.ofSeconds(30)),
				new EvalioProperties.Privacy(5),
				new EvalioProperties.Sync(enabled, cron),
				new EvalioProperties.Retention(purgeMonth, purgeDay, 365),
				new EvalioProperties.Security(List.of()),
				new EvalioProperties.Institution("IUT Montpellier-Sète", "BUT Informatique"));
	}

}
