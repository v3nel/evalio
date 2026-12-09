package fr.evalio.backend.features.retention;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.web.RequestIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.support.CronExpression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RetentionJobTest {

	private final RetentionService service = Mockito.mock(RetentionService.class);

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withBean(RetentionService.class, () -> service)
		.withUserConfiguration(RetentionJob.class);

	@AfterEach
	void clearMdc() {
		MDC.clear();
	}

	@Test
	void callsPurgeAllDue() {
		when(service.purgeAllDue()).thenReturn(List.of(new PurgeReport("2026-2027", false, Map.of("grade", 3L))));

		new RetentionJob(service).purgeClosedYears();

		verify(service).purgeAllDue();
	}

	@Test
	void nothingToPurgeIsNotAnError() {
		when(service.purgeAllDue()).thenReturn(List.of());

		assertThatCode(() -> new RetentionJob(service).purgeClosedYears()).doesNotThrowAnyException();
	}

	@Test
	void runningSyncPostponesThePurgeWithoutThrowing() {
		when(service.purgeAllDue()).thenThrow(ConflictException.syncRunning("en cours"));

		assertThatCode(() -> new RetentionJob(service).purgeClosedYears()).doesNotThrowAnyException();
	}

	@Test
	void unexpectedErrorsDoNotReachTheSchedulerSoTheJobKeepsRunning() {
		when(service.purgeAllDue()).thenThrow(new IllegalStateException("base indisponible"));
		RetentionJob job = new RetentionJob(service);

		assertThatCode(job::purgeClosedYears).doesNotThrowAnyException();
		assertThatCode(job::purgeClosedYears).doesNotThrowAnyException();
		verify(service, Mockito.times(2)).purgeAllDue();
	}

	@Test
	void setsARequestIdDuringThePurgeAndClearsItAfterwards() {
		AtomicReference<String> seen = new AtomicReference<>();
		when(service.purgeAllDue()).thenAnswer(invocation -> {
			seen.set(MDC.get(RequestIdFilter.MDC_KEY));
			return List.of();
		});

		new RetentionJob(service).purgeClosedYears();

		assertThat(seen.get()).startsWith("job-").hasSize("job-".length() + 36);
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void clearsTheRequestIdEvenWhenThePurgeFails() {
		when(service.purgeAllDue()).thenThrow(new IllegalStateException("boom"));

		new RetentionJob(service).purgeClosedYears();

		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	// --- activation --------------------------------------------------------------------------------------------------

	@Test
	void jobIsActiveWhenThePropertyIsMissing() {
		// une obligation RGPD ne doit pas dépendre d'une propriété qu'on aurait oublié de poser en prod
		runner.run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(RetentionJob.class));
	}

	@Test
	void jobCanBeDisabled() {
		runner.withPropertyValues("evalio.retention.enabled=false")
			.run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(RetentionJob.class));
	}

	@Test
	void testProfileDisablesTheJob() {
		withProfileYaml("test").run(ctx -> {
			assertThat(ctx).hasNotFailed().doesNotHaveBean(RetentionJob.class);
			assertThat(ctx.getEnvironment().getProperty("evalio.retention.enabled")).isEqualTo("false");
		});
	}

	@Test
	void devAndProdProfilesRunTheJobDailyAt3() {
		for (String profile : List.of("dev", "prod")) {
			withProfileYaml(profile).run(ctx -> {
				assertThat(ctx).hasSingleBean(RetentionJob.class);
				assertThat(ctx.getEnvironment().getProperty("evalio.retention.cron")).isEqualTo("0 0 3 * * *")
					.isEqualTo(RetentionJob.DEFAULT_CRON);
			});
		}
	}

	@Test
	void aMissedPassIsCaughtUpTheNextDayAt3() {
		CronExpression cron = CronExpression.parse(RetentionJob.DEFAULT_CRON);
		ZoneId paris = ZoneId.of("Europe/Paris");

		// 20 août 2027 à 3 h : le passage du jour ; si l'application était arrêtée, celui du 21 août rattrape
		assertThat(cron.next(ZonedDateTime.of(2027, 8, 19, 12, 0, 0, 0, paris)))
			.isEqualTo(ZonedDateTime.of(2027, 8, 20, 3, 0, 0, 0, paris));
		assertThat(cron.next(ZonedDateTime.of(2027, 8, 20, 3, 0, 0, 0, paris)))
			.isEqualTo(ZonedDateTime.of(2027, 8, 21, 3, 0, 0, 0, paris));
	}

	private ApplicationContextRunner withProfileYaml(String profile) {
		List<PropertySource<?>> sources = new ArrayList<>(loadYaml("application-" + profile + ".yml"));
		sources.addAll(loadYaml("application.yml"));
		return runner.withInitializer(ctx -> {
			ctx.getEnvironment().setActiveProfiles(profile);
			sources.forEach(ctx.getEnvironment().getPropertySources()::addLast);
		});
	}

	private static List<PropertySource<?>> loadYaml(String file) {
		try {
			return new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
