package fr.evalio.backend.features.user;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.features.user.dto.SettingsPatch;
import fr.evalio.backend.features.user.dto.UserSettingsDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link SettingsService} sur un vrai PostgreSQL. La classe n'est pas enveloppée dans une transaction de test
 * ({@code NOT_SUPPORTED}) : chaque appel du service valide sa propre transaction, comme en production, ce qui permet de
 * tester les appels concurrents. Les comptes créés sont supprimés après chaque test (cascade vers
 * {@code user_settings}).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ TestcontainersConfiguration.class, SettingsService.class })
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SettingsServiceTest {

	@Autowired
	private SettingsService service;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserSettingsRepository settings;

	@Autowired
	private JdbcTemplate jdbc;

	private final List<UUID> createdUsers = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		createdUsers.forEach(id -> jdbc.update("delete from app_user where id = ?", id));
	}

	@Test
	void getCreatesDefaultsWhenMissing() {
		UUID userId = newUser();
		assertThat(settings.findById(userId)).isEmpty();

		UserSettingsDto dto = service.get(userId);

		assertThat(dto).isEqualTo(new UserSettingsDto(Theme.SYSTEM, false));
		assertThat(settings.findById(userId)).isPresent();
		// Contenu réel de la ligne, tel que stocké (minuscules, contrainte SQL).
		assertThat(jdbc.queryForObject("select theme from user_settings where user_id = ?", String.class, userId))
			.isEqualTo("system");
	}

	@Test
	void getIsIdempotentAndKeepsExistingValues() {
		UUID userId = newUser();
		service.patch(userId, new SettingsPatch(Theme.DARK, true));

		assertThat(service.get(userId)).isEqualTo(new UserSettingsDto(Theme.DARK, true));
		assertThat(service.get(userId)).isEqualTo(new UserSettingsDto(Theme.DARK, true));
		assertThat(rows(userId)).isEqualTo(1);
	}

	@Test
	void patchThemeOnlyKeepsNotifyOnNewGrade() {
		UUID userId = newUser();
		service.patch(userId, new SettingsPatch(null, true));

		UserSettingsDto dto = service.patch(userId, new SettingsPatch(Theme.LIGHT, null));

		assertThat(dto).isEqualTo(new UserSettingsDto(Theme.LIGHT, true));
		assertThat(service.get(userId)).isEqualTo(dto);
	}

	@Test
	void patchNotifyOnlyKeepsTheme() {
		UUID userId = newUser();
		service.patch(userId, new SettingsPatch(Theme.DARK, null));

		UserSettingsDto dto = service.patch(userId, new SettingsPatch(null, true));

		assertThat(dto).isEqualTo(new UserSettingsDto(Theme.DARK, true));
	}

	@Test
	void patchCanTurnNotifyBackToFalse() {
		UUID userId = newUser();
		service.patch(userId, new SettingsPatch(null, true));

		assertThat(service.patch(userId, new SettingsPatch(null, false)).notifyOnNewGrade()).isFalse();
	}

	@Test
	void emptyPatchReturnsCurrentSettingsAndCreatesDefaults() {
		UUID userId = newUser();

		assertThat(service.patch(userId, new SettingsPatch(null, null)))
			.isEqualTo(new UserSettingsDto(Theme.SYSTEM, false));
		assertThat(rows(userId)).isEqualTo(1);
	}

	@Test
	void settingsAreIsolatedBetweenUsers() {
		UUID alice = newUser();
		UUID bob = newUser();

		service.patch(alice, new SettingsPatch(Theme.DARK, true));

		assertThat(service.get(bob)).isEqualTo(new UserSettingsDto(Theme.SYSTEM, false));
	}

	@Test
	void concurrentFirstReadsCreateASingleRowWithoutError() throws Exception {
		UUID userId = newUser();
		int threads = 8;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<UserSettingsDto>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				results.add(pool.submit(() -> {
					start.await();
					return service.get(userId);
				}));
			}
			start.countDown();
			for (Future<UserSettingsDto> result : results) {
				assertThat(result.get()).isEqualTo(new UserSettingsDto(Theme.SYSTEM, false));
			}
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(rows(userId)).isEqualTo(1);
	}

	@Test
	void concurrentPatchesOnDifferentFieldsDoNotOverwriteEachOther() throws Exception {
		UUID userId = newUser();
		service.get(userId);
		int rounds = 20;
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int i = 0; i < rounds; i++) {
				service.patch(userId, new SettingsPatch(Theme.SYSTEM, false));
				CountDownLatch start = new CountDownLatch(1);
				Future<?> theme = pool.submit(() -> {
					start.await();
					return service.patch(userId, new SettingsPatch(Theme.DARK, null));
				});
				Future<?> notify = pool.submit(() -> {
					start.await();
					return service.patch(userId, new SettingsPatch(null, true));
				});
				start.countDown();
				theme.get();
				notify.get();
				assertThat(service.get(userId)).isEqualTo(new UserSettingsDto(Theme.DARK, true));
			}
		}
		finally {
			pool.shutdownNow();
		}
	}

	private UUID newUser() {
		AppUser user = users.saveAndFlush(
				new AppUser("settings-" + UUID.randomUUID(), null, Role.STUDENT, Instant.parse("2026-12-01T10:00:00Z")));
		createdUsers.add(user.getId());
		return user.getId();
	}

	private int rows(UUID userId) {
		return jdbc.queryForObject("select count(*) from user_settings where user_id = ?", Integer.class, userId);
	}

}
