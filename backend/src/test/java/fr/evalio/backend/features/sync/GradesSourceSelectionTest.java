package fr.evalio.backend.features.sync;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import fr.evalio.backend.features.sync.mock.MockGradesSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/** Quel bean {@link GradesSource} existe selon {@code evalio.grades-source} et le profil. */
class GradesSourceSelectionTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(MockGradesSource.class);

	@Test
	void mockIsSelectedWhenPropertyIsMock() {
		runner.withPropertyValues("evalio.grades-source=mock").run(ctx -> {
			assertThat(ctx).hasSingleBean(GradesSource.class);
			assertThat(ctx.getBean(GradesSource.class)).isInstanceOf(MockGradesSource.class);
		});
	}

	@Test
	void mockIsAbsentWhenPropertyIsScodoc() {
		runner.withPropertyValues("evalio.grades-source=scodoc").run(ctx -> {
			assertThat(ctx).hasNotFailed();
			assertThat(ctx).doesNotHaveBean(MockGradesSource.class);
			assertThat(ctx).doesNotHaveBean(GradesSource.class);
		});
	}

	@Test
	void mockIsAbsentWhenPropertyIsMissing() {
		runner.run(ctx -> assertThat(ctx).doesNotHaveBean(GradesSource.class));
	}

	@Test
	void mockRefusesToStartInProdProfile() {
		runner.withPropertyValues("evalio.grades-source=mock")
			.withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("prod"))
			.run(ctx -> {
				assertThat(ctx).hasFailed();
				assertThat(ctx.getStartupFailure()).rootCause()
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("interdit en profil prod");
			});
	}

	@Test
	void devProfileSelectsMock() {
		withProfileYaml("dev").run(ctx -> assertThat(ctx).getBean(GradesSource.class)
			.isInstanceOf(MockGradesSource.class));
	}

	@Test
	void testProfileSelectsMock() {
		withProfileYaml("test").run(ctx -> assertThat(ctx).getBean(GradesSource.class)
			.isInstanceOf(MockGradesSource.class));
	}

	@Test
	void prodProfileHasNoMock() {
		withProfileYaml("prod").run(ctx -> {
			assertThat(ctx).hasNotFailed();
			assertThat(ctx.getEnvironment().getProperty("evalio.grades-source")).isEqualTo("scodoc");
			assertThat(ctx).doesNotHaveBean(GradesSource.class);
		});
	}

	/** Le runner avec le profil actif et les propriétés du vrai {@code application-<profil>.yml}. */
	private ApplicationContextRunner withProfileYaml(String profile) {
		List<PropertySource<?>> sources = loadYaml("application-" + profile + ".yml");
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
