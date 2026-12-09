package fr.evalio.backend.features.admin;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import fr.evalio.backend.common.web.RequestIdFilter;
import fr.evalio.backend.features.sync.SyncService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminSyncLauncherTest {

	private final SyncService syncService = mock(SyncService.class);

	private final AdminSyncLauncher launcher = new AdminSyncLauncher(syncService);

	@AfterEach
	void cleanMdc() {
		MDC.clear();
	}

	@Test
	void setsTheMdcDuringTheRunAndClearsItAfter() {
		UUID runId = UUID.randomUUID();
		AtomicReference<String> seenRunId = new AtomicReference<>();
		AtomicReference<String> seenRequestId = new AtomicReference<>();
		when(syncService.execute(runId)).thenAnswer(i -> {
			seenRunId.set(MDC.get(SyncService.MDC_SYNC_RUN_ID));
			seenRequestId.set(MDC.get(RequestIdFilter.MDC_KEY));
			return null;
		});

		launcher.launch(runId, UUID.randomUUID().toString(), "req-1");

		assertThat(seenRunId).hasValue(runId.toString());
		assertThat(seenRequestId).hasValue("req-1");
		assertThat(MDC.get(SyncService.MDC_SYNC_RUN_ID)).isNull();
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void clearsTheMdcAndSwallowsAnUnexpectedFailure() {
		UUID runId = UUID.randomUUID();
		when(syncService.execute(runId)).thenThrow(new IllegalStateException("boom"));

		launcher.launch(runId, UUID.randomUUID().toString(), null);

		verify(syncService).execute(runId);
		assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
	}

}
