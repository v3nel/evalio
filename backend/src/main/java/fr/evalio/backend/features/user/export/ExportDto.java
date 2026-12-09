package fr.evalio.backend.features.user.export;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import fr.evalio.backend.features.user.dto.StudentProfileDto;
import fr.evalio.backend.features.user.dto.UserSettingsDto;
import org.jspecify.annotations.Nullable;

/**
 * Contenu du fichier {@code GET /api/me/export} (droit d'accès et de portabilité, RGPD art. 15 et 20) : tout ce
 * qu'Evalio détient sur le compte connecté, et rien d'autre.
 *
 * <p>
 * DTO dédié, jamais une entité : aucun identifiant ScoDoc ({@code etudid}, {@code formsemestre_id}…), aucun
 * {@code cas_uid}, aucune empreinte, aucun identifiant d'un autre compte. Les seuls uuid sont ceux des semestres
 * (identifiants Evalio, pour relier inscriptions, notes et moyennes). Pour un compte sans étudiant lié (admin),
 * {@code profile} est {@code null} et les trois listes sont vides : l'export ne contient que le compte et ses réglages.
 *
 * @param generatedAt instant de génération (horloge de l'application)
 * @param account le compte Evalio
 * @param profile profil de l'étudiant, tel que {@code GET /api/me} le renvoie ; {@code null} sans étudiant lié
 * @param settings réglages du compte (défauts si jamais modifiés)
 * @param enrollments semestres auxquels l'étudiant est inscrit
 * @param grades notes, une par évaluation
 * @param officialAverages moyennes officielles ScoDoc de l'étudiant (semestre, UE, module, module dans une UE)
 * @param lastSyncAt fin de la dernière synchronisation ScoDoc réussie ({@code null} si aucune)
 * @param purgeOn date prévue de suppression des données d'étudiant ; {@code null} sans étudiant lié
 * @param notice rappel en français : source des données, responsable de traitement, date de purge
 */
public record ExportDto(
		Instant generatedAt,
		AccountExport account,
		@Nullable StudentProfileDto profile,
		UserSettingsDto settings,
		List<EnrollmentExport> enrollments,
		List<GradeExport> grades,
		List<OfficialAverageExport> officialAverages,
		@Nullable Instant lastSyncAt,
		@Nullable LocalDate purgeOn,
		String notice) {

	/**
	 * @param role {@code STUDENT} ou {@code ADMIN}
	 * @param previousLoginAt connexion précédente ({@code null} à la première connexion) ; sert aux notes « nouvelles »
	 */
	public record AccountExport(String role, Instant createdAt, Instant lastLoginAt, @Nullable Instant previousLoginAt) {
	}

	/** @param state état ScoDoc : {@code I} inscrit, {@code D} démissionnaire, {@code DEF} défaillant */
	public record EnrollmentExport(
			UUID semesterId,
			String semesterCode,
			String semesterLabel,
			String academicYear,
			LocalDate startDate,
			LocalDate endDate,
			String group,
			String state) {
	}

	/**
	 * @param status {@code NOTE}, {@code ABS}, {@code ABJ}, {@code DISP} ou {@code ATT}
	 * @param score note brute, {@code null} sauf pour {@code NOTE} et {@code ABS}
	 * @param firstSeenAt quand Evalio a vu la note pour la première fois
	 */
	public record GradeExport(
			UUID semesterId,
			String semesterCode,
			String moduleCode,
			String moduleTitle,
			String evaluationTitle,
			String evaluationType,
			@Nullable LocalDate evaluationDate,
			BigDecimal coefficient,
			String status,
			@Nullable BigDecimal score,
			BigDecimal maxScore,
			Instant firstSeenAt,
			Instant updatedAt) {
	}

	/**
	 * Moyenne officielle de l'étudiant. Les statistiques de promo (moyenne, effectif) ne sont pas exportées : elles
	 * décrivent d'autres personnes, pas le titulaire.
	 *
	 * @param scope {@code SEMESTER}, {@code UE}, {@code MODULE} ou {@code MODULE_IN_UE}
	 * @param ueCode code de l'UE ({@code UE} et {@code MODULE_IN_UE}), sinon {@code null}
	 * @param moduleCode code du module ({@code MODULE} et {@code MODULE_IN_UE}), sinon {@code null}
	 * @param value moyenne sur 20
	 * @param rank rang dans la promo, si ScoDoc le publie
	 */
	public record OfficialAverageExport(
			UUID semesterId,
			String semesterCode,
			String scope,
			@Nullable String ueCode,
			@Nullable String ueTitle,
			@Nullable String moduleCode,
			@Nullable String moduleTitle,
			BigDecimal value,
			@Nullable Integer rank) {
	}

}
