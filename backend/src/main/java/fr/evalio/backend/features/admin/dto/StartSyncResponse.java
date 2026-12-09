package fr.evalio.backend.features.admin.dto;

import java.util.UUID;

/**
 * Réponse 202 de {@code POST /api/admin/sync} : le run est créé ({@code RUNNING}) et s'exécute en arrière-plan ; son
 * avancement se suit sur {@code GET /api/admin/sync/runs/{runId}} (en-tête {@code Location}).
 */
public record StartSyncResponse(UUID runId) {

}
