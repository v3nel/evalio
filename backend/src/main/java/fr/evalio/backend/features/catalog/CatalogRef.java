package fr.evalio.backend.features.catalog;

import java.util.UUID;

/**
 * Correspondance id Evalio ↔ id ScoDoc d'un élément du référentiel, lue par la synchronisation (issue 11).
 *
 * @param id         uuid Evalio
 * @param externalId id côté source (ue_id, moduleimpl_id, evaluation_id)
 * @param code       code de l'UE ou du module ; pour une évaluation, code de son module
 */
public record CatalogRef(UUID id, long externalId, String code) {
}
