package fr.evalio.backend.config;

import java.time.Duration;
import java.time.MonthDay;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class EvalioPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(TestConfig.class);

	private static final String[] VALID_PROPERTIES = {
			"evalio.cas.enabled=true",
			"evalio.cas.server-url=https://cas.umontpellier.fr/cas",
			"evalio.cas.service-url=https://evalio.example.org/login/cas",
			"evalio.cas.key=test-only-key",
			"evalio.scodoc.base-url=https://scodoc.example.org",
			"evalio.scodoc.dept=INFO",
			"evalio.scodoc.username=svc-evalio",
			"evalio.scodoc.password=secret",
			"evalio.privacy.min-group-size=5",
			"evalio.sync.enabled=true",
			"evalio.sync.cron=0 0 4 * * *",
			"evalio.retention.purge-month=8",
			"evalio.retention.purge-day=20",
			"evalio.retention.access-log-days=365"
	};

	@Test
	void bindsValidProperties() {
		runner.withPropertyValues(VALID_PROPERTIES).run(context -> {
			assertThat(context).hasNotFailed();
			EvalioProperties props = context.getBean(EvalioProperties.class);

			assertThat(props.cas().enabled()).isTrue();
			assertThat(props.cas().serverUrl()).isEqualTo("https://cas.umontpellier.fr/cas");
			assertThat(props.cas().serviceUrl()).isEqualTo("https://evalio.example.org/login/cas");
			assertThat(props.cas().key()).isEqualTo("test-only-key");
			assertThat(props.cas().validationTimeout()).isEqualTo(Duration.ofSeconds(5));
			assertThat(props.scodoc().baseUrl()).isEqualTo("https://scodoc.example.org");
			assertThat(props.scodoc().dept()).isEqualTo("INFO");
			assertThat(props.scodoc().username()).isEqualTo("svc-evalio");
			assertThat(props.scodoc().password()).isEqualTo("secret");
			assertThat(props.scodoc().connectTimeout()).isEqualTo(Duration.ofSeconds(5));
			assertThat(props.scodoc().readTimeout()).isEqualTo(Duration.ofSeconds(30));
			assertThat(props.privacy().minGroupSize()).isEqualTo(5);
			assertThat(props.sync().enabled()).isTrue();
			assertThat(props.sync().cron()).isEqualTo("0 0 4 * * *");
			assertThat(props.retention().purgeDate()).isEqualTo(MonthDay.of(8, 20));
			assertThat(props.retention().accessLogDays()).isEqualTo(365);
		});
	}

	@Test
	void casAttributesAndAdminsHaveSafeDefaults() {
		runner.withPropertyValues(VALID_PROPERTIES).run(context -> {
			EvalioProperties props = context.getBean(EvalioProperties.class);
			assertThat(props.cas().attributes().nip()).isEqualTo("supannEtuId");
			assertThat(props.cas().attributes().email()).isEqualTo("mail");
			assertThat(props.security().adminCasUids()).isEmpty();
			assertThat(props.security().isAdmin("anyone")).isFalse();
		});
	}

	@Test
	void bindsCasAttributesAndAdminCasUids() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.cas.attributes.nip=numEtu", "evalio.cas.attributes.email=email",
					"evalio.security.admin-cas-uids= admin1 ,,admin2")
			.run(context -> {
				EvalioProperties props = context.getBean(EvalioProperties.class);
				assertThat(props.cas().attributes().nip()).isEqualTo("numEtu");
				assertThat(props.cas().attributes().email()).isEqualTo("email");
				assertThat(props.security().adminCasUids()).containsExactly("admin1", "admin2");
				assertThat(props.security().isAdmin("admin2")).isTrue();
				assertThat(props.security().isAdmin("ADMIN2")).isFalse();
				assertThat(props.security().isAdmin(null)).isFalse();
			});
	}

	@Test
	void emptyAdminListBindsToNoAdmin() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.security.admin-cas-uids=")
			.run(context -> assertThat(context.getBean(EvalioProperties.class).security().adminCasUids()).isEmpty());
	}

	@Test
	void failsWhenACasAttributeNameIsBlank() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.cas.attributes.nip=")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void bindsCustomScodocTimeouts() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.scodoc.connect-timeout=2s", "evalio.scodoc.read-timeout=500ms")
			.run(context -> {
				EvalioProperties.Scodoc scodoc = context.getBean(EvalioProperties.class).scodoc();
				assertThat(scodoc.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
				assertThat(scodoc.readTimeout()).isEqualTo(Duration.ofMillis(500));
			});
	}

	@Test
	void bindsCasValidationTimeout() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.cas.validation-timeout=2s")
			.run(context -> assertThat(context.getBean(EvalioProperties.class).cas().validationTimeout())
				.isEqualTo(Duration.ofSeconds(2)));
	}

	@Test
	void failsWhenCasKeyIsBlank() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.cas.key=")
			.run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
			});
	}

	@Test
	void failsWhenRequiredScodocBaseUrlIsMissing() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.scodoc.base-url=")
			.run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
			});
	}

	@Test
	void failsWhenRequiredNestedGroupIsMissing() {
		runner.withPropertyValues(
				"evalio.scodoc.base-url=https://scodoc.example.org",
				"evalio.scodoc.dept=INFO",
				"evalio.privacy.min-group-size=5",
				"evalio.sync.enabled=false",
				"evalio.sync.cron=0 0 4 * * *",
				"evalio.retention.purge-month=8",
				"evalio.retention.purge-day=20",
				"evalio.retention.access-log-days=365")
			.run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
			});
	}

	@Test
	void failsWhenMinGroupSizeIsLessThanOne() {
		runner.withPropertyValues(VALID_PROPERTIES)
			.withPropertyValues("evalio.privacy.min-group-size=0")
			.run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
			});
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(EvalioProperties.class)
	static class TestConfig {
	}

}
