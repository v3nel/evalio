package fr.evalio.backend.config;

import java.time.Duration;
import java.time.MonthDay;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "evalio")
@Validated
public record EvalioProperties(
		@NotNull @Valid Cas cas,
		@NotNull @Valid Scodoc scodoc,
		@NotNull @Valid Privacy privacy,
		@NotNull @Valid Sync sync,
		@NotNull @Valid Retention retention) {

	/**
	 * CAS de l'ENT.
	 *
	 * @param enabled active le login CAS ({@code /api/auth/cas/login} et {@code /login/cas})
	 * @param serverUrl préfixe du serveur CAS, ex. {@code https://cas.umontpellier.fr/cas}
	 * @param serviceUrl URL de retour enregistrée auprès du CAS, identique à la validation, ex.
	 * {@code https://evalio.example.org/login/cas}
	 * @param key secret du {@code CasAuthenticationProvider} (variable {@code EVALIO_CAS_KEY}, obligatoire en prod)
	 * @param validationTimeout délai maximal (connexion et lecture) de l'appel serveur à serveur qui valide le ticket
	 */
	public record Cas(
			boolean enabled,
			@NotBlank String serverUrl,
			@NotBlank String serviceUrl,
			@NotBlank String key,
			@DefaultValue("5s") @NotNull Duration validationTimeout) {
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
