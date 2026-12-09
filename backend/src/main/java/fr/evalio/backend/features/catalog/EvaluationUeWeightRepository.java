package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Poids des évaluations vers les UE (BUT) : écrits par la synchronisation (issue 11). */
public interface EvaluationUeWeightRepository extends JpaRepository<EvaluationUeWeight, EvaluationUeWeightId> {

	/** Upsert idempotent : réécrit la ligne seulement si le poids a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into evaluation_ue_weight (evaluation_id, ue_id, weight)
			values (:evaluationId, :ueId, :weight)
			on conflict (evaluation_id, ue_id) do update
			  set weight = excluded.weight
			  where evaluation_ue_weight.weight is distinct from excluded.weight
			""", nativeQuery = true)
	int upsert(@Param("evaluationId") UUID evaluationId, @Param("ueId") UUID ueId,
			@Param("weight") BigDecimal weight);

	/** Supprime les poids de l'évaluation vers les UE qui ne sont plus dans le programme. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = "delete from evaluation_ue_weight where evaluation_id = :evaluationId and ue_id not in (:keptUeIds)",
			nativeQuery = true)
	int deleteOthers(@Param("evaluationId") UUID evaluationId, @Param("keptUeIds") Collection<UUID> keptUeIds);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = "delete from evaluation_ue_weight where evaluation_id = :evaluationId", nativeQuery = true)
	int deleteAllOfEvaluation(@Param("evaluationId") UUID evaluationId);

}
