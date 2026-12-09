package fr.evalio.backend.features.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import fr.evalio.backend.config.EvalioProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Prochain déclenchement du cron de production, toujours calculé à l'heure de Paris. */
class SyncScheduleTest {

	private static final String PROD_CRON = "0 */30 7-21 * * MON-SAT";

	/** Lundi 7 décembre 2026, 7 h 10 à Paris (6 h 10 UTC). */
	private static final Instant MONDAY_7_10 = Instant.parse("2026-12-07T06:10:00Z");

	@Test
	void nextTriggerIsTheNextHalfHour() {
		assertThat(schedule(true, PROD_CRON).nextTriggerAfter(MONDAY_7_10))
			.contains(paris("2026-12-07T07:30:00"));
	}

	@Test
	void firstTriggerOfTheDayIsAtSeven() {
		assertThat(schedule(true, PROD_CRON).nextTriggerAfter(Instant.parse("2026-12-07T05:59:59Z")))
			.contains(paris("2026-12-07T07:00:00"));
	}

	@Test
	void lastTriggerOfTheDayIsAtNineThirtyPm() {
		SyncSchedule schedule = schedule(true, PROD_CRON);
		// lundi 21 h 10 → 21 h 30, puis mardi 7 h
		assertThat(schedule.nextTriggerAfter(Instant.parse("2026-12-07T20:10:00Z")))
			.contains(paris("2026-12-07T21:30:00"));
		assertThat(schedule.nextTriggerAfter(Instant.parse("2026-12-07T20:30:00Z")))
			.contains(paris("2026-12-08T07:00:00"));
	}

	@Test
	void noTriggerOnSunday() {
		// samedi 5 décembre, 21 h 45 → lundi 7 h
		assertThat(schedule(true, PROD_CRON).nextTriggerAfter(Instant.parse("2026-12-05T20:45:00Z")))
			.contains(paris("2026-12-07T07:00:00"));
	}

	@Test
	void followsParisSummerTime() {
		// lundi 1er juin 2026, 6 h 50 à Paris (UTC+2) → 7 h à Paris, soit 5 h UTC
		assertThat(schedule(true, PROD_CRON).nextTriggerAfter(Instant.parse("2026-06-01T04:50:00Z")))
			.hasValueSatisfying(next -> assertThat(next.toInstant()).isEqualTo(Instant.parse("2026-06-01T05:00:00Z")));
	}

	@Test
	void nextTriggerUsesTheClockWhateverItsZone() {
		// horloge en UTC (JVM d'un conteneur) : le cron reste à l'heure de Paris
		SyncSchedule schedule = new SyncSchedule(properties(true, PROD_CRON), Clock.fixed(MONDAY_7_10, ZoneOffset.UTC));

		assertThat(schedule.nextTrigger()).contains(paris("2026-12-07T07:30:00"));
		assertThat(schedule.enabled()).isTrue();
		assertThat(schedule.cron()).isEqualTo(PROD_CRON);
	}

	@Test
	void noNextTriggerWhenSyncIsDisabled() {
		SyncSchedule schedule = schedule(false, PROD_CRON);

		assertThat(schedule.enabled()).isFalse();
		assertThat(schedule.nextTrigger()).isEmpty();
	}

	@Test
	void dashCronDisablesTheSchedule() {
		SyncSchedule schedule = schedule(true, "-");

		assertThat(schedule.enabled()).isFalse();
		assertThat(schedule.nextTrigger()).isEmpty();
	}

	@Test
	void invalidCronFailsAtStartupEvenWhenDisabled() {
		// cron Unix à 5 champs : refusé par Spring, qui attend 6 champs (secondes d'abord)
		assertThatThrownBy(() -> schedule(false, "*/30 7-21 * * MON-SAT"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("evalio.sync.cron invalide");
	}

	private static SyncSchedule schedule(boolean enabled, String cron) {
		return new SyncSchedule(properties(enabled, cron), Clock.fixed(MONDAY_7_10, ZoneOffset.UTC));
	}

	private static ZonedDateTime paris(String localDateTime) {
		return ZonedDateTime.parse(localDateTime + "+01:00[Europe/Paris]");
	}

	private static EvalioProperties properties(boolean enabled, String cron) {
		return new EvalioProperties(
				new EvalioProperties.Cas(false, "http://cas", "http://service", "test-key", Duration.ofSeconds(5),
						new EvalioProperties.Cas.Attributes("supannEtuId", "mail")),
				new EvalioProperties.Scodoc("http://scodoc", "INFO", "", "", Duration.ofSeconds(5),
						Duration.ofSeconds(30)),
				new EvalioProperties.Privacy(5),
				new EvalioProperties.Sync(enabled, cron),
				new EvalioProperties.Retention(8, 20, 365),
				new EvalioProperties.Security(List.of()),
				new EvalioProperties.Institution("IUT Montpellier-Sète", "BUT Informatique"));
	}

}
