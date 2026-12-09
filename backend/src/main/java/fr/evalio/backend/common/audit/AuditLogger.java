package fr.evalio.backend.common.audit;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Écrit dans {@code audit_log} (V4). <strong>Aucune donnée personnelle</strong> : l'acteur est un id technique
 * ({@code app_user.id}), la cible un identifiant technique préfixé ({@code student:<uuid>}, {@code user:<uuid>}) et
 * les détails des valeurs non identifiantes (clé de rapprochement, rôle…), jamais un nom, un e-mail, un NIP ni un
 * {@code cas_uid}.
 *
 * <p>
 * L'horodatage vient de l'{@link Clock} injectée (comme la date de purge, avec laquelle il est comparé : la purge
 * supprime les lignes antérieures à une date), pas de {@code now()} de la base.
 *
 * <p>
 * Insertion SQL directe plutôt qu'une entité JPA : le journal est en écriture seule ici, et {@code details} est un
 * {@code jsonb}. Participe à la transaction en cours : une action annulée n'est pas journalisée.
 */
@Component
public class AuditLogger {

	/** Création d'un compte Evalio au premier login CAS. */
	public static final String ACCOUNT_CREATED = "ACCOUNT_CREATED";

	/** Rattachement d'un compte à un étudiant ScoDoc. */
	public static final String LINK = "LINK";

	/** Changement du rôle stocké d'un compte (ex. ajout ou retrait de {@code evalio.security.admin-cas-uids}). */
	public static final String ROLE_CHANGED = "ROLE_CHANGED";

	/** Lancement manuel d'une synchronisation par un admin ({@code POST /api/admin/sync}). */
	public static final String SYNC_TRIGGERED = "SYNC_TRIGGERED";

	/** Purge RGPD d'une année universitaire, réelle ou dry-run ({@code POST /api/admin/retention/purge}, job). */
	public static final String PURGE = "PURGE";

	/** Export des données du compte par son titulaire (droit d'accès RGPD, {@code GET /api/me/export}). */
	public static final String EXPORT = "EXPORT";

	private final JdbcClient jdbc;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	public AuditLogger(JdbcClient jdbc, JsonMapper jsonMapper, Clock clock) {
		this.jdbc = jdbc;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	public void record(@Nullable UUID actorUserId, String action, @Nullable String target,
			Map<String, ?> details) {
		jdbc.sql("""
				insert into audit_log (at, actor_user_id, action, target, details)
				values (:at, :actor, :action, :target, cast(:details as jsonb))
				""")
			.param("at", clock.instant().atOffset(ZoneOffset.UTC))
			.param("actor", actorUserId)
			.param("action", action)
			.param("target", target)
			.param("details", details.isEmpty() ? null : jsonMapper.writeValueAsString(details))
			.update();
	}

	public static String studentTarget(UUID studentId) {
		return "student:" + studentId;
	}

	public static String userTarget(UUID userId) {
		return "user:" + userId;
	}

	/** Cible d'une purge : le libellé de l'année (« 2026-2027 »), jamais une donnée personnelle. */
	public static String academicYearTarget(String label) {
		return "academic_year:" + label;
	}

	public static String syncRunTarget(UUID runId) {
		return "sync_run:" + runId;
	}

}
