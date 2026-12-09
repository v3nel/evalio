import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import {
  evaluationStatusKind,
  featureFlagKeys,
  formatDayMonthYear,
  formatGrade,
  formatGradeShort,
  GRADE_STATUS_LABELS,
  type GradeStatus,
  gradeTone,
  isNotFound,
  type ModuleDetail,
  plural,
} from '@evalio/shared'
import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { ContentSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import {
  BandDivider,
  Breadcrumb,
  Page,
  PageHeading,
  SummaryBand,
} from '@/components/layout/Page.tsx'
import { Note } from '@/components/Note.tsx'
import { Statut } from '@/components/Statut.tsx'
import NotFoundPage from '@/features/errors/pages/NotFoundPage.tsx'
import { useFeatureFlag } from '@/hooks/useFeatureFlag.ts'
import { useModule } from '@/hooks/useGrades.ts'
import { useSemester } from '@/hooks/useSemester.ts'
import { cn } from '@/lib/utils.ts'

const scoreClass = {
  good: 'text-good',
  warn: 'text-warn',
  bad: 'text-bad',
  neutral: 'text-ink',
}

type Filter = 'all' | GradeStatus

const FILTERS: Filter[] = ['all', 'NOTE', 'ABS', 'ABJ', 'DISP', 'ATT']

function filterLabel(filter: Filter): string {
  return filter === 'all' ? 'Tous les statuts' : GRADE_STATUS_LABELS[filter]
}

function absencesLabel(count: number): string {
  if (count === 0) return 'Aucune absence non justifiée'
  if (count === 1) return 'dont une absence notée 0/20'
  return `dont ${count} absences notées 0/20`
}

function promotionGapLabel(gap: number): string {
  if (Math.abs(gap) < 0.005) return 'Au niveau de la promotion'
  const formatted = formatGrade(Math.abs(gap))
  return gap > 0 ? `${formatted} au-dessus de la promotion` : `${formatted} sous la promotion`
}

/** Écart avec la promotion, derrière le flag d'UI `beta-promotion-comparison`. */
function PromotionGap({ module }: { module: ModuleDetail }) {
  const enabled = useFeatureFlag(featureFlagKeys.betaPromotionComparison, false)
  if (!enabled || module.average == null || module.promotionAverage == null) return null
  return (
    <p className="text-[11px] leading-4 text-muted">
      <span className="mr-2 inline-flex items-center rounded-lg bg-brand-soft px-2 py-1 font-medium text-brand">
        Bêta
      </span>
      {promotionGapLabel(module.average - module.promotionAverage)}
    </p>
  )
}

/** Figma « 04 · Détail d'une ressource ». */
export default function ResourceDetailPage() {
  const { moduleId } = useParams()
  const { student, semesters } = useSemester()
  const query = useModule(moduleId)
  const [filter, setFilter] = useState<Filter>('all')

  const evaluations = useMemo(() => {
    const list = query.data?.evaluations ?? []
    return filter === 'all' ? list : list.filter((item) => item.grade.status === filter)
  }, [query.data, filter])

  if (query.isPending) return <ContentSkeleton label="Chargement de la ressource…" />
  if (query.isError && isNotFound(query.error)) return <NotFoundPage embedded />
  if (query.isError) {
    return <ErrorState error={query.error} onRetry={() => void query.refetch()} />
  }

  const module = query.data
  const tone = gradeTone(module.average)
  const kind = module.kind === 'SAE' ? 'SAÉ' : 'ressource'
  const semesterLabel = semesters.find((item) => item.id === module.semesterId)?.label

  return (
    <Page title={`${module.code} · ${module.title}`} className="gap-4">
      <Breadcrumb items={[{ label: 'Mes notes', to: '/notes' }, { label: module.code }]} />
      <PageHeading
        title={module.title}
        subtitle={[module.code, semesterLabel, student.formation].filter(Boolean).join(' · ')}
      />

      <SummaryBand label={`Synthèse de la ${kind}`}>
        <div className="flex shrink-0 flex-col gap-1 lg:w-[280px]">
          <p className="text-xs leading-[17px] font-medium text-muted">Moyenne de la {kind}</p>
          <p className="flex items-baseline gap-2">
            <span
              data-tone={tone}
              className={cn('text-4xl leading-[52px] font-semibold tabular-nums', scoreClass[tone])}
            >
              {formatGrade(module.average)}
            </span>
            <span className="text-sm leading-5 text-muted">/20</span>
          </p>
        </div>
        <BandDivider />
        <div className="flex shrink-0 flex-col gap-2 lg:w-60">
          <p className="text-[22px] leading-8 font-semibold text-ink">
            {plural(module.countedEvaluations, 'évaluation')}
          </p>
          <p className="text-xs leading-[17px] text-muted">
            prise{module.countedEvaluations > 1 ? 's' : ''} en compte sur {module.totalEvaluations}
          </p>
          <p className="text-[11px] leading-4 text-muted">{absencesLabel(module.absencesAsZero)}</p>
        </div>
        <BandDivider />
        <div className="flex min-w-0 flex-1 flex-col gap-2 text-muted">
          <p className="text-xs leading-[17px] font-medium">Moyenne de la promotion</p>
          {module.promotionAverage != null ? (
            <>
              <p className="text-xl leading-[29px] font-medium">
                {formatGrade(module.promotionAverage)} /20
              </p>
              <p className="text-[11px] leading-4">
                {plural(module.promotionCount, 'étudiant')} · À titre indicatif
              </p>
            </>
          ) : (
            <>
              <p className="text-xl leading-[29px] font-medium">Non communiquée</p>
              <p className="text-[11px] leading-4">
                Groupe trop petit ou moyenne non publiée par ScoDoc
              </p>
            </>
          )}
        </div>
      </SummaryBand>

      <PromotionGap module={module} />

      <section
        aria-labelledby="evaluations-title"
        className="flex flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
      >
        <div className="flex flex-wrap items-center gap-2">
          <h2 id="evaluations-title" className="text-[17px] leading-[25px] font-semibold text-ink">
            Évaluations
          </h2>
          <Statut
            kind="count"
            label={String(module.evaluations.length)}
            className="rounded-full px-2"
          />
          <div className="flex-1" />
          <div className="relative">
            <label htmlFor="status-filter" className="sr-only">
              Filtrer par statut
            </label>
            <select
              id="status-filter"
              value={filter}
              onChange={(event) => setFilter(event.target.value as Filter)}
              className="h-8 cursor-pointer appearance-none rounded-lg border border-line bg-surface py-1 pr-7 pl-2 text-xs font-medium text-ink"
            >
              {FILTERS.map((item) => (
                <option key={item} value={item}>
                  {filterLabel(item)}
                </option>
              ))}
            </select>
            <span
              aria-hidden="true"
              className="pointer-events-none absolute top-1/2 right-2 -translate-y-1/2 text-xs text-muted"
            >
              ⌄
            </span>
          </div>
        </div>

        {module.evaluations.length === 0 ? (
          <EmptyState variant="inline" title="Aucune évaluation pour l’instant.">
            Les évaluations apparaîtront ici dès leur publication.
          </EmptyState>
        ) : evaluations.length === 0 ? (
          <EmptyState variant="inline" title="Aucune évaluation avec ce statut." />
        ) : (
          <div
            className="-mx-5 overflow-x-auto px-5 sm:mx-0 sm:px-0"
            role="region"
            aria-labelledby="evaluations-title"
            tabIndex={0}
          >
            <table className="w-full min-w-[640px] border-collapse text-left">
              <caption className="sr-only">
                Évaluations de {module.code} ({filterLabel(filter).toLowerCase()})
              </caption>
              <thead>
                <tr className="h-10 bg-canvas text-[10px] leading-[15px] font-semibold tracking-[0.4px] text-muted uppercase">
                  <th scope="col" className="rounded-l-lg px-4 font-semibold">
                    Évaluation
                  </th>
                  <th scope="col" className="w-16 font-semibold">
                    Type
                  </th>
                  <th scope="col" className="w-[104px] font-semibold">
                    Date
                  </th>
                  <th scope="col" className="w-14 text-right font-semibold">
                    Coef.
                  </th>
                  <th scope="col" className="w-20 text-right font-semibold">
                    Note /20
                  </th>
                  <th scope="col" className="w-36 rounded-r-lg pl-4 font-semibold">
                    Statut
                  </th>
                </tr>
              </thead>
              <tbody>
                {evaluations.map((evaluation) => (
                  <tr key={evaluation.id} className="h-14 border-b border-line last:border-b-0">
                    <th scope="row" className="px-4 py-2 font-normal">
                      <span className="block text-[13px] leading-[19px] font-medium text-ink">
                        {evaluation.title}
                      </span>
                      {evaluation.isNew ? (
                        <span className="block text-[10px] leading-[15px] font-medium text-brand">
                          Nouvelle note publiée
                        </span>
                      ) : null}
                    </th>
                    <td className="text-xs leading-[17px] font-medium text-muted">
                      {evaluation.type}
                    </td>
                    <td className="text-xs leading-[17px] text-muted">
                      {formatDayMonthYear(evaluation.date)}
                    </td>
                    <td className="text-right text-[13px] leading-[19px] text-ink tabular-nums">
                      {formatGradeShort(evaluation.coefficient)}
                    </td>
                    <td className="text-right">
                      <Note value={evaluation.grade.score} status={evaluation.grade.status} />
                    </td>
                    <td className="pl-4">
                      <Statut kind={evaluationStatusKind(evaluation)} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {module.weightedFormula ? (
          <p className="text-[11px] leading-4 text-muted">
            Moyenne pondérée : {module.weightedFormula}
          </p>
        ) : null}
      </section>

      <div className="flex flex-col gap-6 lg:flex-row">
        <section
          aria-labelledby="understand-title"
          className="flex min-w-0 flex-1 flex-col gap-3 rounded-lg border border-line bg-canvas p-5 sm:p-6"
        >
          <h2 id="understand-title" className="text-[15px] leading-[22px] font-semibold text-ink">
            Comprendre votre moyenne
          </h2>
          <p className="text-xs leading-[17px] text-muted">
            Une absence non justifiée compte comme 0/20. Les absences justifiées et les évaluations
            en attente sont exclues du calcul.
          </p>
        </section>
        <section
          aria-labelledby="contributes-title"
          className="flex w-full flex-col gap-3 rounded-lg border border-line bg-surface p-5 sm:p-6 lg:w-[400px] lg:shrink-0"
        >
          <h2 id="contributes-title" className="text-[15px] leading-[22px] font-semibold text-ink">
            Cette {kind} contribue à
          </h2>
          {module.ueContributions.length === 0 ? (
            <EmptyState variant="inline" title="Aucune UE renseignée." />
          ) : (
            <ul className="flex flex-col">
              {module.ueContributions.map((contribution) => (
                <li
                  key={contribution.ueId}
                  className="flex items-start gap-3 border-b border-line py-3 first:pt-0 last:border-b-0 last:pb-0"
                >
                  <Link
                    to={`/ue/${encodeURIComponent(contribution.ueId)}`}
                    className="text-xs font-medium text-brand hover:underline"
                  >
                    {contribution.code} · {contribution.title}
                  </Link>
                  <div className="flex-1" />
                  <p className="text-[11px] leading-4 whitespace-nowrap text-muted">
                    Coefficient {formatGradeShort(contribution.coefficient)}
                  </p>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      <footer className="text-[11px] leading-4 text-muted">
        Les notes sont synchronisées depuis votre ENT. En cas d’erreur, contactez votre enseignant.
      </footer>
    </Page>
  )
}
