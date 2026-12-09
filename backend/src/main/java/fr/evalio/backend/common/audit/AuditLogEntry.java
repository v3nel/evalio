package fr.evalio.backend.common.audit;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Une ligne de {@code audit_log}, telle que l'admin la consulte ({@code GET /api/admin/audit}). Aucune donnée
 * personnelle : uniquement des identifiants techniques (voir {@link AuditLogger}).
 *
 * @param actorUserId {@code app_user.id} de l'auteur, {@code null} pour une action système ou un compte purgé
 * @param target      cible technique préfixée ({@code sync_run:<uuid>}, {@code user:<uuid>}…)
 * @param details     contexte sans donnée personnelle (objet JSON), {@code null} si vide
 */
public record AuditLogEntry(
		UUID id,
		Instant at,
		@Nullable UUID actorUserId,
		String action,
		@Nullable String target,
		@Schema(implementation = Object.class, types = { "object" }, description = "Détails de l'action (objet JSON libre, sans donnée personnelle)")
		@Nullable JsonNode details) {

}
