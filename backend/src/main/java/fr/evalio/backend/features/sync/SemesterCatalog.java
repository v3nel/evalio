package fr.evalio.backend.features.sync;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Référentiel d'un semestre tel qu'écrit en base par {@link SyncWriter#upsertCatalog} : les uuid Evalio dont les
 * bulletins ont besoin, calculés une seule fois par semestre plutôt qu'à chaque étudiant.
 *
 * @param ueIds         uuid des UE indexés par code d'UE
 * @param moduleIds     uuid des modules indexés par code de module
 * @param evaluationIds uuid des évaluations indexés par id côté source ; contient aussi les évaluations vues lors
 *                      d'un run précédent
 */
public record SemesterCatalog(
		UUID semesterId,
		UUID academicYearId,
		Map<String, UUID> ueIds,
		Map<String, UUID> moduleIds,
		Map<Long, UUID> evaluationIds) {

	public SemesterCatalog {
		Objects.requireNonNull(semesterId, "semesterId");
		Objects.requireNonNull(academicYearId, "academicYearId");
		ueIds = Map.copyOf(ueIds);
		moduleIds = Map.copyOf(moduleIds);
		evaluationIds = Map.copyOf(evaluationIds);
	}

}
