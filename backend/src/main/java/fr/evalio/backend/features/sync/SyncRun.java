package fr.evalio.backend.features.sync;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Une exécution de la synchronisation (table {@code sync_run}). Aucune donnée personnelle : {@code triggeredBy} est
 * un identifiant pseudonymisé, {@code errorSummary} ne contient que des identifiants techniques.
 */
@Entity
@Table(name = "sync_run")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SyncRun {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Enumerated(EnumType.STRING)
	@Column(name = "trigger", nullable = false)
	private SyncTrigger trigger;

	@Column(name = "triggered_by")
	private @Nullable String triggeredBy;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private SyncStatus status;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private @Nullable Instant finishedAt;

	@Column(name = "students", nullable = false)
	private int students;

	@Column(name = "grades_upserted", nullable = false)
	private int gradesUpserted;

	@Column(name = "errors", nullable = false)
	private int errors;

	@Column(name = "error_summary")
	private @Nullable String errorSummary;

	/** Un nouveau run, à l'état {@code RUNNING}. */
	public static SyncRun start(SyncTrigger trigger, @Nullable String triggeredBy, Instant startedAt) {
		SyncRun run = new SyncRun();
		run.trigger = Objects.requireNonNull(trigger, "trigger");
		run.triggeredBy = triggeredBy;
		run.status = SyncStatus.RUNNING;
		run.startedAt = Objects.requireNonNull(startedAt, "startedAt");
		return run;
	}

	/**
	 * Termine le run. {@code finishedAt} est ramené à {@code startedAt} si l'horloge a reculé (contrainte
	 * {@code chk_sync_run_dates}).
	 */
	public void finish(SyncStatus status, Instant finishedAt, int students, int gradesUpserted, int errors,
			@Nullable String errorSummary) {
		if (status == SyncStatus.RUNNING) {
			throw new IllegalArgumentException("Un run terminé ne peut pas être RUNNING");
		}
		this.status = status;
		this.finishedAt = finishedAt.isBefore(startedAt) ? startedAt : finishedAt;
		this.students = students;
		this.gradesUpserted = gradesUpserted;
		this.errors = errors;
		this.errorSummary = errorSummary;
	}

	@Override
	public String toString() {
		return "SyncRun[" + id + ", " + status + "]";
	}

}
