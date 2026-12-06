import { useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useParams } from 'react-router'
import {
  formatGrade,
  formatGradeShort,
  formatPoints,
  formatUpcomingMeta,
  gradeTone,
  isNotFound,
  moduleKindLabel,
  plural,
  pointsToThreshold,
  requiredGradeForThreshold,
  simulationOutcome,
  ueWeightedSum,
  type UeDetail,
  type UpcomingEvaluation,
  VALIDATION_THRESHOLD,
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
import { ModuleTable } from '@/components/ModuleTable.tsx'
import { Statut } from '@/components/Statut.tsx'
import NotFoundPage from '@/features/errors/pages/NotFoundPage.tsx'
import { useUe } from '@/hooks/useGrades.ts'
import { useSemester } from '@/hooks/useSemester.ts'
import { cn } from '@/lib/utils.ts'

const scoreClass = {
  good: 'text-good',
  warn: 'text-warn',
  bad: 'text-bad',
  neutral: 'text-ink',
}

function hypothesis(selected: UpcomingEvaluation): string {
  const kind = moduleKindLabel(selected.moduleKind)
  const current = formatGrade(selected.currentModuleAverage)
  const share =
    Math.abs(selected.weightInModule - 0.5) < 0.001
      ? `Cette évaluation compte autant que la note actuelle de la ${kind} (${current}/20).`
      : `Cette évaluation compte pour ${Math.round(selected.weightInModule * 100)} % de la ${kind}, dont la moyenne actuelle est de ${current}/20.`
  return `Hypothèse : les autres moyennes restent inchangées. ${share}`
}

function Simulator({ ue }: { ue: UeDetail }) {
  const [upcomingId, setUpcomingId] = useState<string | undefined>(undefined)
  const selected =
    ue.upcomingEvaluations.find((item) => item.id === upcomingId) ?? ue.upcomingEvaluations[0]
  const outcome = simulationOutcome(selected ? requiredGradeForThreshold(ue, selected) : null)

  return (
    <section
      id="simulateur"
      aria-labelledby="simulateur-title"
      className="flex scroll-mt-24 flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
    >
      <div className="flex items-start gap-2">
        <h2
          id="simulateur-title"
          tabIndex={-1}
          className="text-[17px] leading-[25px] font-semibold text-ink"
        >
          Quelle note me faut-il ?
        </h2>
        <div className="flex-1" />
        <Statut kind="simulation" />
      </div>
      {selected ? (
        <div className="flex flex-col gap-4 md:flex-row md:items-center md:gap-6">
          <div className="flex min-w-0 flex-col gap-2 md:w-[488px] md:shrink-0">
            <label
              htmlFor="upcoming-select"
              className="text-[11px] leading-4 font-medium text-muted"
            >
              Évaluation à venir
            </label>
            <div className="relative">
              <select
                id="upcoming-select"
                value={selected.id}
                onChange={(event) => setUpcomingId(event.target.value)}
                className="h-11 w-full cursor-pointer appearance-none rounded-lg border border-line bg-surface py-3 pr-9 pl-3 text-[13px] leading-[19px] font-medium text-ink"
              >
                {ue.upcomingEvaluations.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.label}
                  </option>
                ))}
              </select>
              <span
                aria-hidden="true"
                className="pointer-events-none absolute top-1/2 right-3 -translate-y-1/2 text-base text-muted"
              >
                ⌄
              </span>
            </div>
            <p className="text-[11px] leading-4 text-muted">{formatUpcomingMeta(selected)}</p>
          </div>
          <div
            className="flex min-w-0 flex-1 flex-col gap-1 rounded-lg bg-brand-soft p-4 text-brand"
            aria-live="polite"
          >
            <p className="text-xs leading-[17px] font-medium">Note minimale pour atteindre 10/20</p>
            {outcome.kind === 'possible' || outcome.kind === 'reached' ? (
              <p className="flex items-baseline gap-2">
                <span className="text-[30px] leading-[44px] font-semibold tabular-nums">
                  {formatGrade(outcome.grade)}
                </span>
                <span className="text-sm leading-5">/20</span>
              </p>
            ) : (
              <p className="text-[15px] leading-[44px] font-semibold">
                {outcome.kind === 'out_of_reach'
                  ? 'Hors d’atteinte avec cette seule évaluation'
                  : 'Calcul impossible (moyenne actuelle inconnue)'}
              </p>
            )}
            {outcome.kind === 'reached' ? (
              <p className="text-[11px] leading-4">
                Le seuil est déjà assuré quelle que soit la note.
              </p>
            ) : null}
          </div>
        </div>
      ) : (
        <EmptyState variant="inline" title="Aucune évaluation à venir sur cette UE.">
          Le simulateur s’activera dès qu’une évaluation sera programmée.
        </EmptyState>
      )}
      <div className="h-px bg-line" aria-hidden="true" />
      <p className="text-[11px] leading-4 text-muted">
        {selected ? hypothesis(selected) : 'Les simulations ne modifient pas vos notes.'}
      </p>
    </section>
  )
}

/** Figma « 03 · Détail d'une UE ». */
export default function UeDetailPage() {
  const { ueId } = useParams()
  const { hash } = useLocation()
  const { student, semesters } = useSemester()
  const query = useUe(ueId)
  const scrolled = useRef(false)

  // Lien « Simuler ma prochaine note → » du tableau de bord : on amène le simulateur à l'écran.
  useEffect(() => {
    if (!query.data || hash !== '#simulateur' || scrolled.current) return
    scrolled.current = true
    const target = document.getElementById('simulateur')
    target?.scrollIntoView?.({ block: 'start' })
    document.getElementById('simulateur-title')?.focus({ preventScroll: true })
  }, [query.data, hash])

  const formula = useMemo(
    () => (query.data ? ueWeightedSum(query.data.modules) : null),
    [query.data],
  )

  if (query.isPending) return <ContentSkeleton label="Chargement de l’UE…" />
  if (query.isError && isNotFound(query.error)) return <NotFoundPage embedded />
  if (query.isError) {
    return <ErrorState error={query.error} onRetry={() => void query.refetch()} />
  }

  const ue = query.data
  const tone = gradeTone(ue.average)
  const missing = pointsToThreshold(ue.average)
  const semesterLabel = semesters.find((item) => item.id === ue.semesterId)?.label

  return (
    <Page title={`${ue.code} · ${ue.title}`}>
      <Breadcrumb items={[{ label: 'Mes UE', to: '/ue' }, { label: ue.code }]} />

      <PageHeading
        title={ue.title}
        subtitle={[ue.code, semesterLabel, student.formation].filter(Boolean).join(' · ')}
        aside={<Statut kind={ue.status} />}
      />

      <SummaryBand label="Synthèse de l’UE">
        <div className="flex shrink-0 flex-col gap-1 lg:w-60">
          <p className="text-xs leading-[17px] font-medium text-muted">Moyenne actuelle de l’UE</p>
          <p className="flex items-baseline gap-1.5">
            <span
              data-tone={tone}
              className={cn('text-4xl leading-[52px] font-semibold tabular-nums', scoreClass[tone])}
            >
              {formatGrade(ue.average)}
            </span>
            <span className="text-sm leading-5 text-muted">/20</span>
          </p>
        </div>
        <BandDivider />
        <div className="flex shrink-0 flex-col gap-1 lg:w-60">
          <p className="text-xs leading-[17px] font-medium text-muted">Objectif de validation</p>
          <p className="text-2xl leading-[35px] font-semibold text-ink">
            {formatGrade(VALIDATION_THRESHOLD)} /20
          </p>
          <p className="text-[11px] leading-4 text-muted">
            {missing > 0 ? `Soit ${formatPoints(missing)} à gagner` : 'Seuil atteint'}
          </p>
        </div>
        <BandDivider />
        <div className="flex min-w-0 flex-1 flex-col gap-2">
          <p className="text-sm leading-5 font-semibold text-ink">Chaque coefficient compte.</p>
          <p className="text-xs leading-[17px] text-muted">
            {plural(ue.modules.length, 'ressource et SAÉ', 'ressources et SAÉs')}{' '}
            {ue.modules.length > 1 ? 'contribuent' : 'contribue'} à cette UE, avec un total de{' '}
            {formatGradeShort(ue.totalCoefficient)} coefficients.
          </p>
        </div>
      </SummaryBand>

      <section
        aria-labelledby="modules-title"
        className="flex flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
      >
        <div className="flex flex-wrap items-baseline gap-2">
          <h2 id="modules-title" className="text-[17px] leading-[25px] font-semibold text-ink">
            Ressources et SAÉs
          </h2>
          <div className="flex-1" />
          <p className="text-xs leading-[17px] text-muted">Coefficients propres à cette UE</p>
        </div>
        {ue.modules.length === 0 ? (
          <EmptyState variant="inline" title="Aucune ressource rattachée à cette UE." />
        ) : (
          <ModuleTable modules={ue.modules} caption={`Ressources et SAÉs de l’${ue.code}`} />
        )}
        {formula && formula.average != null ? (
          <p className="text-[11px] leading-4 text-muted">
            Moyenne pondérée : {formatGrade(formula.points)} points ÷{' '}
            {formatGradeShort(formula.coefficients)} coefficients = {formatGrade(formula.average)}
            /20
          </p>
        ) : null}
      </section>

      <Simulator ue={ue} />

      <footer className="text-[11px] leading-4 text-muted">
        Validation définitive après délibération du jury. Les simulations ne modifient pas vos
        notes.
      </footer>
    </Page>
  )
}
