package fr.evalio.backend.features.grades;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GradeRepository extends JpaRepository<Grade, GradeId> {

	/** Notes de l'étudiant dans un module, évaluation chargée en une requête (pas de N+1). */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			where g.id.studentId = :studentId
			  and ev.module.id = :moduleId
			order by ev.evalDate, ev.title
			""")
	List<Grade> findByStudentAndModule(@Param("studentId") UUID studentId, @Param("moduleId") UUID moduleId);

	/**
	 * Toutes les notes de l'étudiant, tous semestres confondus, évaluation, module et semestre chargés en une requête
	 * (export RGPD). Filtrées par {@code student_id} uniquement.
	 */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			join fetch ev.module m
			join fetch m.semester s
			where g.id.studentId = :studentId
			order by s.startDate, s.id, m.code, ev.evalDate nulls last, ev.title, ev.id
			""")
	List<Grade> findAllForStudent(@Param("studentId") UUID studentId);

	/** Toutes les notes de l'étudiant pour un semestre, évaluation et module chargés. */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			join fetch ev.module m
			where g.id.studentId = :studentId
			  and m.semester.id = :semesterId
			""")
	List<Grade> findByStudentAndSemester(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId);

	/**
	 * Toutes les évaluations d'un module avec la note de l'étudiant (null si elle n'a pas encore de ligne
	 * {@code grade}), en <strong>une seule requête</strong> : jointure externe sur la clé (étudiant, évaluation), donc
	 * pas de N+1 et aucune note d'un autre étudiant. De la plus récente à la plus ancienne, sans date en dernier.
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.EvaluationWithGrade(ev, g)
			from Evaluation ev
			left join Grade g on g.id.evaluationId = ev.id and g.id.studentId = :studentId
			where ev.module.id = :moduleId
			order by ev.evalDate desc nulls last, ev.title, ev.id
			""")
	List<EvaluationWithGrade> findEvaluationsWithGrades(@Param("studentId") UUID studentId,
			@Param("moduleId") UUID moduleId);

	/**
	 * Évaluations de plusieurs modules avec la note de l'étudiant (null sans ligne {@code grade}), en <strong>une seule
	 * requête</strong> (issue 22 : UE, dont les modules viennent de {@code module_ue_coefficient}). Même jointure
	 * externe que {@link #findEvaluationsWithGrades} : aucune note d'un autre étudiant. Les évaluations sans date sont en
	 * dernier ; {@code moduleIds} ne doit pas être vide.
	 */
	@Query("""
			select new fr.evalio.backend.features.grades.EvaluationWithGrade(ev, g)
			from Evaluation ev
			left join Grade g on g.id.evaluationId = ev.id and g.id.studentId = :studentId
			where ev.module.id in :moduleIds
			order by ev.evalDate nulls last, ev.title, ev.id
			""")
	List<EvaluationWithGrade> findEvaluationsWithGradesOfModules(@Param("studentId") UUID studentId,
			@Param("moduleIds") Collection<UUID> moduleIds);

	/**
	 * Dernières notes de l'étudiant pour un semestre, de la plus récemment vue à la plus ancienne
	 * ({@code first_seen_at} décroissant), évaluation et module chargés en une requête. Les lignes {@code ATT} (en
	 * attente : pas encore de note) sont exclues. Aucune note d'un autre étudiant ni d'un autre semestre.
	 * Tableau de bord (issue 23) : {@code PageRequest.of(0, 10)}.
	 */
	@Query("""
			select g from Grade g
			join fetch g.evaluation ev
			join fetch ev.module m
			where g.id.studentId = :studentId
			  and m.semester.id = :semesterId
			  and g.status <> fr.evalio.backend.features.grades.GradeStatus.ATT
			order by g.firstSeenAt desc, ev.evalDate desc nulls last, ev.title, ev.id
			""")
	List<Grade> findRecentForStudent(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId,
			Pageable limit);

	/**
	 * Upsert idempotent (issue 11). {@code first_seen_at} n'est jamais réécrit : c'est la date à laquelle Evalio a vu
	 * la note pour la première fois (notes « nouvelles »). Le {@code where ... is distinct from} évite de réécrire une
	 * note inchangée : {@code updated_at} ne bouge que si la note change, et la requête renvoie 0 dans ce cas.
	 *
	 * @return 1 si la note a été insérée ou modifiée, 0 si elle était déjà à jour
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			insert into grade (student_id, evaluation_id, status, score, max_score, first_seen_at, updated_at)
			values (:studentId, :evaluationId, :status, cast(:score as numeric), :maxScore, now(), now())
			on conflict (student_id, evaluation_id) do update
			  set status = excluded.status, score = excluded.score,
			      max_score = excluded.max_score, updated_at = now()
			  where (grade.status, grade.score, grade.max_score)
			        is distinct from (excluded.status, excluded.score, excluded.max_score)
			""", nativeQuery = true)
	int upsert(@Param("studentId") UUID studentId, @Param("evaluationId") UUID evaluationId,
			@Param("status") String status, @Param("score") BigDecimal score, @Param("maxScore") BigDecimal maxScore);

	/** Supprime les notes de l'étudiant pour ce semestre, sauf celles des évaluations conservées. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			delete from grade g
			using evaluation e, module m
			where g.evaluation_id = e.id and e.module_id = m.id
			  and g.student_id = :studentId and m.semester_id = :semesterId
			  and g.evaluation_id not in (:keptEvaluationIds)
			""", nativeQuery = true)
	int deleteOthersInSemester(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId,
			@Param("keptEvaluationIds") Collection<UUID> keptEvaluationIds);

	/** Supprime toutes les notes de l'étudiant pour ce semestre. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			delete from grade g
			using evaluation e, module m
			where g.evaluation_id = e.id and e.module_id = m.id
			  and g.student_id = :studentId and m.semester_id = :semesterId
			""", nativeQuery = true)
	int deleteAllInSemester(@Param("studentId") UUID studentId, @Param("semesterId") UUID semesterId);

}
