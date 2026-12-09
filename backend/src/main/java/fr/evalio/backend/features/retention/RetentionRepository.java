package fr.evalio.backend.features.retention;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Comptage et suppression de la purge annuelle (issue 27), en SQL direct.
 *
 * <p>
 * La suppression d'une année est un seul {@code delete from academic_year} : la cascade SQL (V1 à V3) supprime les
 * semestres, UE, modules, évaluations, poids et coefficients, les étudiants de l'année, leurs inscriptions, notes et
 * moyennes, <b>et leurs comptes</b> ({@code app_user.student_id on delete cascade}) avec leurs préférences. Il reste à
 * supprimer à part ce que la cascade n'atteint pas : les comptes sans étudiant inactifs, et les journaux
 * ({@code sync_run}, {@code audit_log}) antérieurs à la date de purge.
 *
 * <p>
 * Les comptages sont faits <b>avant</b> la suppression (après, les lignes n'existent plus et une cascade ne dit pas
 * combien elle a supprimé). Ils décrivent la cascade <em>réelle</em>, pas celle qu'on attend : pour chaque table, ils
 * prennent l'union de tous les chemins de cascade qui l'atteignent (par exemple une note disparaît avec son étudiant
 * <em>ou</em> avec son évaluation). {@code RetentionIT} vérifie, table par table, qu'ils égalent la différence
 * réelle avant/après.
 *
 * <p>
 * Aucune méthode ne porte de donnée personnelle : des identifiants techniques en entrée, des compteurs en sortie.
 */
@Repository
public class RetentionRepository {

	/** Clé du compteur des comptes sans étudiant supprimés pour inactivité (sous-ensemble à part de {@code app_user}). */
	public static final String APP_USER_UNLINKED = "app_user_unlinked";

	/**
	 * Tables purgées. Garde-fou : {@code RetentionSchemaGuardTest} échoue si le schéma contient une table qui n'est ni
	 * ici ni dans {@link #NOT_CONCERNED_TABLES}, pour qu'une table ajoutée plus tard ne passe pas à travers la purge.
	 */
	public static final Set<String> PURGED_TABLES = Set.of("academic_year", "semester", "ue", "module",
			"module_ue_coefficient", "evaluation", "evaluation_ue_weight", "student", "enrollment", "grade",
			"official_average", "app_user", "user_settings", "sync_run", "audit_log");

	/** Tables du schéma sans donnée à purger : l'historique des migrations Flyway (aucune donnée personnelle). */
	public static final Set<String> NOT_CONCERNED_TABLES = Set.of("flyway_schema_history");

	/** Clés de {@link PurgeReport#deleted()}, dans l'ordre de présentation (les plus volumineuses d'abord). */
	public static final List<String> COUNTER_KEYS = List.of("grade", "official_average", "enrollment",
			"evaluation_ue_weight", "evaluation", "module_ue_coefficient", "module", "ue", "semester", "student",
			"user_settings", "app_user", APP_USER_UNLINKED, "academic_year", "sync_run", "audit_log");

	/**
	 * Ensembles de lignes atteints par la cascade depuis une année. {@code :yearId} est l'année ; {@code :inactiveBefore}
	 * la date avant laquelle un compte sans étudiant est inactif.
	 */
	private static final String COUNT_SQL = """
			with sem as (select id from semester where academic_year_id = :yearId),
			     stu as (select id from student where academic_year_id = :yearId),
			     ue_y as (select id from ue where semester_id in (select id from sem)),
			     mod_y as (select id from module where semester_id in (select id from sem)),
			     eval_y as (select id from evaluation where module_id in (select id from mod_y)),
			     usr as (select id from app_user where student_id in (select id from stu)),
			     usr_unlinked as (select id from app_user where student_id is null and last_login_at < :inactiveBefore)
			select
			  (select count(*) from grade
			     where student_id in (select id from stu) or evaluation_id in (select id from eval_y)) as grade,
			  (select count(*) from official_average
			     where student_id in (select id from stu) or semester_id in (select id from sem)
			        or ue_id in (select id from ue_y) or module_id in (select id from mod_y)) as official_average,
			  (select count(*) from enrollment
			     where student_id in (select id from stu) or semester_id in (select id from sem)) as enrollment,
			  (select count(*) from evaluation_ue_weight
			     where evaluation_id in (select id from eval_y) or ue_id in (select id from ue_y))
			     as evaluation_ue_weight,
			  (select count(*) from eval_y) as evaluation,
			  (select count(*) from module_ue_coefficient
			     where module_id in (select id from mod_y) or ue_id in (select id from ue_y))
			     as module_ue_coefficient,
			  (select count(*) from mod_y) as module,
			  (select count(*) from ue_y) as ue,
			  (select count(*) from sem) as semester,
			  (select count(*) from stu) as student,
			  (select count(*) from user_settings
			     where user_id in (select id from usr) or user_id in (select id from usr_unlinked)) as user_settings,
			  (select count(*) from usr) as app_user,
			  (select count(*) from usr_unlinked) as app_user_unlinked,
			  (select count(*) from academic_year where id = :yearId) as academic_year,
			  (select count(*) from sync_run where started_at < :logsBefore) as sync_run,
			  (select count(*) from audit_log where at < :logsBefore) as audit_log
			""";

	private final JdbcClient jdbc;

	public RetentionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Lignes qu'une purge de cette année supprimerait, par table (clés : {@link #COUNTER_KEYS}).
	 *
	 * @param logsBefore {@code sync_run} et {@code audit_log} antérieurs à cet instant (la date de purge)
	 * @param inactiveBefore comptes sans étudiant dont la dernière connexion précède cet instant
	 */
	public Map<String, Long> count(UUID yearId, OffsetDateTime logsBefore, OffsetDateTime inactiveBefore) {
		Map<String, Object> row = jdbc.sql(COUNT_SQL)
			.param("yearId", yearId)
			.param("logsBefore", logsBefore)
			.param("inactiveBefore", inactiveBefore)
			.query()
			.singleRow();
		Map<String, Long> counts = new LinkedHashMap<>();
		for (String key : COUNTER_KEYS) {
			counts.put(key, ((Number) row.get(key)).longValue());
		}
		return counts;
	}

	/** Supprime l'année et, par cascade SQL, tout ce qui en dépend (comptes liés compris). @return lignes supprimées */
	public int deleteAcademicYear(UUID yearId) {
		return jdbc.sql("delete from academic_year where id = :id").param("id", yearId).update();
	}

	/** Supprime les comptes sans étudiant inactifs ; leurs préférences partent en cascade. */
	public int deleteInactiveUnlinkedUsers(OffsetDateTime inactiveBefore) {
		return jdbc.sql("delete from app_user where student_id is null and last_login_at < :before")
			.param("before", inactiveBefore)
			.update();
	}

	public int deleteSyncRunsBefore(OffsetDateTime before) {
		return jdbc.sql("delete from sync_run where started_at < :before").param("before", before).update();
	}

	public int deleteAuditLogBefore(OffsetDateTime before) {
		return jdbc.sql("delete from audit_log where at < :before").param("before", before).update();
	}

}
