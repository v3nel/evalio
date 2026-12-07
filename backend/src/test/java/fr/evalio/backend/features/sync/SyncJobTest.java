package fr.evalio.backend.features.sync;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import fr.evalio.backend.common.error.ConflictException;
import fr.evalio.backend.common.web.RequestIdFilter;
import fr.evalio.backend.config.SchedulingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SyncJobTest {

	private final SyncService service = Mockito.mock(SyncService.class);

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withBean(SyncService.class, () -> service)
		.withUserConfiguration(SyncJob.class);

	@AfterEach
	void clearMdc() {
		MDC.clear();
	}

	// --- appel du service --------------------------------------------------------------------------------------------

	@Test
	void callsSyncServiceWithScheduledTrigger() {
		when(service.run(any(), any())).thenReturn(report(SyncStatus.SUCCESS));

		new SyncJob(service).runScheduledSync();

		verify(service).run(SyncTrigger.SCHEDULED, "system");
	}

	@Test
	void swallowsConflictWhenARunIsAlreadyRunning() {
		when(service.run(any(), any())).thenThrow(ConflictException.syncRunning("Une synchronisation est déjà en cours"));

		assertThatCode(() -> new SyncJob(service).runScheduledSync()).doesNotThrowAnyException();
	}

	@Test
	void swallowsUnexpectedErrorsSoTheJobKeepsRunning() {
		when(service.run(any(), any())).thenThrow(new IllegalStateException("base indisponible"));

		SyncJob job = new SyncJob(service);

		assertThatCode(job::runScheduledSync).doesNotThrowAnyException();
		assertThatCode(job::runScheduledSync).doesNotThrowAnyException();
		verify(service, Mockito.times(2)).run(SyncTrigger.SCHEDULED, "system");
	}

	@Test
	void failedRunDoesNotThrow() {
		when(service.run(any(), any())).thenReturn(report(SyncStatus.FAILED));

		assertThatCode(() -> new SyncJob(service).runScheduledSync()).doesNotThrowAnyException();
	}

	@Test
	void setsARequestIdDuringTheRunAndClearsItAfterwards() {
		AtomicReference<String> seen = new AtomicReference<>();
		when(service.run(any(), anyString())).thenAnswer(invocation -> {
			seen.set(MDC.get(RequestIdFilter.MDC_KEY));
			return report(SyncStatus.SUCCESS);
		});

		new SyncJob(service).runScheduledSync();

		assertThat(seen.get()).startsWith("job-").hasSize("job-".length() + 36);
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void clearsTheRequestIdEvenWhenTheRunFails() {
		when(service.run(any(), any())).thenThrow(new IllegalStateException("boom"));

		new SyncJob(service).runScheduledSync();

		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	// --- activation --------------------------------------------------------------------------------------------------

	@Test
	void jobBeanIsAbsentWhenSyncDisabled() {
		runner.withPropertyValues("evalio.sync.enabled=false")
			.run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(SyncJob.class));
	}

	@Test
	void jobBeanIsAbsentWhenPropertyIsMissing() {
		runner.run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(SyncJob.class));
	}

	@Test
	void jobBeanIsPresentWhenSyncEnabled() {
		runner.withPropertyValues("evalio.sync.enabled=true")
			.run(ctx -> assertThat(ctx).hasSingleBean(SyncJob.class));
	}

	@Test
	void testProfileDisablesTheJob() {
		withProfileYaml("test").run(ctx -> {
			assertThat(ctx).hasNotFailed().doesNotHaveBean(SyncJob.class);
			assertThat(ctx.getEnvironment().getProperty("evalio.sync.enabled")).isEqualTo("false");
		});
	}

	@Test
	void devProfileUsesAShortCronAndIsOffByDefault() {
		withProfileYaml("dev").run(ctx -> {
			assertThat(ctx).doesNotHaveBean(SyncJob.class);
			assertThat(ctx.getEnvironment().getProperty("evalio.sync.cron")).isEqualTo("0 */2 * * * *");
		});
	}

	@Test
	void prodProfileRunsEveryHalfHourDuringTheDay() {
		withProfileYaml("prod").run(ctx -> {
			assertThat(ctx).hasSingleBean(SyncJob.class);
			assertThat(ctx.getEnvironment().getProperty("evalio.sync.cron")).isEqualTo("0 */30 7-21 * * MON-SAT");
		});
	}

	// --- planificateur -----------------------------------------------------------------------------------------------

	/**
	 * Avec le planificateur auto-configuré par Spring Boot et un cron à chaque seconde, un run qui dure 1,5 s n'est
	 * jamais doublé par le suivant : l'échéance suivante n'est calculée qu'à la fin du run.
	 */
	@Test
	void aLongRunDoesNotOverlapWithTheNextOne() {
		AtomicInteger running = new AtomicInteger();
		AtomicInteger maxRunning = new AtomicInteger();
		AtomicInteger calls = new AtomicInteger();
		when(service.run(any(), any())).thenAnswer(invocation -> {
			maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
			try {
				Thread.sleep(1500);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt(); // fermeture du contexte de test
			}
			finally {
				running.decrementAndGet();
				calls.incrementAndGet();
			}
			return report(SyncStatus.SUCCESS);
		});

		scheduledRunner().withPropertyValues("evalio.sync.enabled=true", "evalio.sync.cron=* * * * * *")
			.run(ctx -> {
				await().atMost(Duration.ofSeconds(10)).until(() -> calls.get() >= 2);
				assertThat(maxRunning.get()).isEqualTo(1);
			});
	}

	/**
	 * Le job utilise le {@code TaskScheduler} de Spring Boot (un seul thread), qui applique
	 * {@code spring.task.scheduling.shutdown.*} (arrêt gracieux de la prod) : aucun planificateur maison.
	 */
	@Test
	void usesSpringBootSchedulerAndItsShutdownProperties() {
		scheduledRunner()
			.withPropertyValues("evalio.sync.enabled=true", "evalio.sync.cron=0 0 4 * * *",
					"spring.task.scheduling.shutdown.await-termination=true",
					"spring.task.scheduling.shutdown.await-termination-period=30s")
			.run(ctx -> {
				assertThat(ctx).hasSingleBean(SyncJob.class).hasSingleBean(TaskScheduler.class);
				ThreadPoolTaskScheduler scheduler = ctx.getBean(ThreadPoolTaskScheduler.class);
				assertThat(scheduler.getPoolSize()).isEqualTo(1);
				assertThat(ReflectionTestUtils.getField(scheduler, "waitForTasksToCompleteOnShutdown")).isEqualTo(true);
				assertThat(ReflectionTestUtils.getField(scheduler, "awaitTerminationMillis")).isEqualTo(30_000L);
			});
	}

	private ApplicationContextRunner scheduledRunner() {
		return runner.withUserConfiguration(SchedulingConfig.class)
			.withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class));
	}

	/** Le runner avec le profil actif, le vrai {@code application-<profil>.yml} puis {@code application.yml}. */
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

	private static SyncReport report(SyncStatus status) {
		return new SyncReport(UUID.randomUUID(), status, Duration.ofMillis(5), 0, 0, 0, 0, 0, 0, 0, 0,
				status == SyncStatus.FAILED ? 1 : 0, null);
	}

}
