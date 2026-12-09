package fr.evalio.backend.config;

import java.time.Duration;
import java.time.MonthDay;
import java.util.List;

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
		@NotNull @Valid Retention retention,
		@NotNull @Valid @DefaultValue Security security,
		@NotNull @Valid @DefaultValue Institution institution) {

	/**
	 * CAS de l'ENT.
	 *
	 * @param enabled active le login CAS ({@code /api/auth/cas/login} et {@code /login/cas})
	 * @param serverUrl préfixe du serveur CAS, ex. {@code https://cas.umontpellier.fr/cas}
	 * @param serviceUrl URL de retour enregistrée auprès du CAS, identique à la validation, ex.
	 * {@code https://evalio.example.org/login/cas}
	 * @param key secret du {@code CasAuthenticationProvider} (variable {@code EVALIO_CAS_KEY}, obligatoire en prod)
	 * @param validationTimeout délai maximal (connexion et lecture) de l'appel serveur à serveur qui valide le ticket
	 * @param attributes noms des attributs CAS utilisés pour retrouver l'étudiant ScoDoc au premier login
	 */
	public record Cas(
			boolean enabled,
			@NotBlank String serverUrl,
			@NotBlank String serviceUrl,
			@NotBlank String key,
			@DefaultValue("5s") @NotNull Duration validationTimeout,
			@NotNull @Valid @DefaultValue Attributes attributes) {

		/**
		 * Noms des attributs renvoyés par le CAS de l'ENT ({@code /p3/serviceValidate}) et rapprochés des champs
		 * ScoDoc. Valeurs par défaut issues du schéma SUPANN, <strong>à confirmer avec la DSI</strong> (issue 01).
		 *
		 * @param nip attribut portant le numéro étudiant, comparé à {@code student.nip} (NIP ScoDoc)
		 * @param email attribut portant l'e-mail institutionnel, comparé sans casse à {@code student.email}
		 */
		public record Attributes(
				@DefaultValue("supannEtuId") @NotBlank String nip,
				@DefaultValue("mail") @NotBlank String email) {
		}
	}

	public record Scodoc(
			@NotBlank String baseUrl,
			@NotBlank String dept,
			String username,
			String password,
			@NotNull @DefaultValue("5s") Duration connectTimeout,
			@NotNull @DefaultValue("30s") Duration readTimeout) {

		/** Vrai si les identifiants du compte de service ScoDoc sont renseignés. */
		public boolean hasCredentials() {
			return username != null && !username.isBlank() && password != null && !password.isBlank();
		}

		/** Masque le mot de passe pour qu'il n'apparaisse jamais dans un log ou un message d'erreur. */
		@Override
		public String toString() {
			return "Scodoc[baseUrl=" + baseUrl + ", dept=" + dept + ", username=" + username
					+ ", password=" + ((password == null || password.isEmpty()) ? "" : "******")
					+ ", connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout + "]";
		}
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

	/**
	 * Rôles applicatifs.
	 *
	 * @param adminCasUids identifiants CAS ({@code cas_uid}, comparaison exacte) qui reçoivent {@code ROLE_ADMIN} à
	 * leur connexion (variable {@code EVALIO_SECURITY_ADMIN_CAS_UIDS}, séparée par des virgules). Relu à chaque
	 * login : retirer un identifiant retire le rôle à la connexion suivante.
	 */
	public record Security(@DefaultValue List<String> adminCasUids) {

		public Security {
			adminCasUids = (adminCasUids == null) ? List.of()
					: adminCasUids.stream().map(String::strip).filter(uid -> !uid.isEmpty()).distinct().toList();
		}

		public boolean isAdmin(String casUid) {
			return casUid != null && adminCasUids.contains(casUid);
		}
	}

	/**
	 * Établissement et formation affichés dans le profil ({@code GET /api/me}, champs {@code campus} et
	 * {@code formation} de {@code StudentProfile}). Ni ScoDoc ni la base ne les portent : une instance d'Evalio sert un
	 * seul département ({@code evalio.scodoc.dept}), donc une seule formation.
	 *
	 * @param campus libellé de l'établissement, ex. {@code IUT Montpellier-Sète}
	 * @param formation libellé de la formation du département synchronisé, ex. {@code BUT Informatique}
	 */
	public record Institution(
			@DefaultValue("IUT Montpellier-Sète") @NotBlank String campus,
			@DefaultValue("BUT Informatique") @NotBlank String formation) {
	}

}
