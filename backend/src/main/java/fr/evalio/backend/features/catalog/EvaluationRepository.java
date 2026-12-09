package fr.evalio.backend.features.catalog;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Évaluations : écrites par la synchronisation (issue 11), jamais lues directement par un service étudiant. */
public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {

	/**
	 * Toutes les évaluations du semestre, y compris celles d'un run précédent ; {@link CatalogRef#code()} est le code
	 * du module évalué.
	 */
	@Query("""
			select new fr.evalio.backend.features.catalog.CatalogRef(e.id, e.scodocEvaluationId, m.code)
			from Evaluation e join e.module m
			where m.semester.id = :semesterId
			""")
	List<CatalogRef> findRefsBySemester(@Param("semesterId") UUID semesterId);

	/** Upsert idempotent : réécrit la ligne seulement si une valeur a changé. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into evaluation (id, scodoc_evaluation_id, module_id, title, type, scodoc_type, eval_date, coefficient)
			values (gen_random_uuid(), :evaluationId, :moduleId, :title, :type, :scodocType, cast(:evalDate as date),
			        :coefficient)
			on conflict (scodoc_evaluation_id) do update
			  set module_id = excluded.module_id, title = excluded.title, type = excluded.type,
			      scodoc_type = excluded.scodoc_type, eval_date = excluded.eval_date,
			      coefficient = excluded.coefficient
			  where (evaluation.module_id, evaluation.title, evaluation.type, evaluation.scodoc_type,
			         evaluation.eval_date, evaluation.coefficient)
			        is distinct from (excluded.module_id, excluded.title, excluded.type, excluded.scodoc_type,
			                          excluded.eval_date, excluded.coefficient)
			""", nativeQuery = true)
	int upsert(@Param("evaluationId") long evaluationId, @Param("moduleId") UUID moduleId,
			@Param("title") String title, @Param("type") String type, @Param("scodocType") int scodocType,
			@Param("evalDate") LocalDate evalDate, @Param("coefficient") BigDecimal coefficient);

}
