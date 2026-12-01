package fr.evalio.backend.config;

import java.time.MonthDay;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Propriétés applicatives Evalio ({@code evalio.*}), validées au démarrage.
 */
@ConfigurationProperties(prefix = "evalio")
@Validated
public record EvalioProperties(
		@NotNull @Valid Cas cas,
		@NotNull @Valid Scodoc scodoc,
		@NotNull @Valid Privacy privacy,
		@NotNull @Valid Sync sync,
		@NotNull @Valid Retention retention) {

	public record Cas(
			boolean enabled,
			@NotBlank String serverUrl,
			@NotBlank String serviceUrl) {
	}

	public record Scodoc(
			@NotBlank String baseUrl,
			@NotBlank String dept,
			String username,
			String password) {
	}

	public record Privacy(@Min(1) int minGroupSize) {
	}

	public record Sync(boolean enabled, @NotBlank String cron) {
	}

	public record Retention(
			@Min(1) @Max(12) int purgeMonth,
			@Min(1) @Max(31) int purgeDay,
			@Min(1) int accessLogDays) {

		public MonthDay purgeDate() {
			return MonthDay.of(purgeMonth, purgeDay);
		}
	}

}
