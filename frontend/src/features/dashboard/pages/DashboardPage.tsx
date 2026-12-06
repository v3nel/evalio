import { Link } from 'react-router'
import {
  formatDayMonth,
  formatGrade,
  formatPoints,
  formatUpdatedAt,
  plural,
  VALIDATION_THRESHOLD,
} from '@evalio/shared'
import { EvolutionChart } from '@/components/charts/EvolutionChart.tsx'
import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { DashboardSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { BandDivider, Page, PageHeading, SummaryBand } from '@/components/layout/Page.tsx'
import { Note } from '@/components/Note.tsx'
import { Statut } from '@/components/Statut.tsx'
import { UeCard } from '@/components/UeCard.tsx'
import { NoSemester } from '@/features/semesters/components/NoSemester.tsx'
import { useDashboard } from '@/hooks/useDashboard.ts'
import { useSemester } from '@/hooks/useSemester.ts'

/** Figma « 02 · Tableau de bord ». */
export default function DashboardPage() {
  const { student, semester, semesterId } = useSemester()
  const dashboard = useDashboard(semesterId)

  if (!semesterId) return <NoSemester title="Tableau de bord" />
  if (dashboard.isPending) return <DashboardSkeleton />
  if (dashboard.isError) {
    return (
      <ErrorState
        error={dashboard.error}
        onRetry={() => void dashboard.refetch()}
        showHomeLink={false}
      />
    )
  }

  const data = dashboard.data
  const ueCount = data.ueAverages.length
  const validatedCount = data.ueAverages.filter(
    (ue) => ue.average != null && ue.average >= VALIDATION_THRESHOLD,
  ).length
  const isEmpty = ueCount === 0 && data.recentGrades.length === 0

  return (
    <Page title="Tableau de bord">
      <PageHeading
        title="Tableau de bord"
        subtitle={`Bonjour ${student.firstName}, voici où vous en êtes ce semestre.`}
        aside={
          <p className="text-[11px] leading-4 text-muted sm:pt-3">
            {formatUpdatedAt(data.lastSyncAt)}
          </p>
        }
      />

      {isEmpty ? (
        <EmptyState title="Pas encore de notes pour ce semestre">
          Vos moyennes, vos UE et vos dernières notes apparaîtront ici dès leur publication dans
          ScoDoc.
        </EmptyState>
      ) : (
        <>
          <SummaryBand label="Synthèse du semestre">
            <div className="flex shrink-0 flex-col gap-1 lg:w-[280px]">
              <p className="text-[13px] leading-[19px] font-medium text-muted">
                Moyenne du semestre
              </p>
              <p className="flex items-baseline gap-2">
                <span className="text-[40px] leading-[58px] font-semibold text-ink tabular-nums">
                  {formatGrade(data.overallAverage)}
                </span>
                <span className="text-base leading-[23px] text-muted">/20</span>
              </p>
              <p className="text-[11px] leading-4 text-muted">
                Moyenne indicative des {plural(ueCount, 'UE', 'UE')}
              </p>
            </div>
            <BandDivider />
            <div className="flex shrink-0 flex-col gap-2 lg:w-[210px]">
              <p className="text-2xl leading-[35px] font-semibold text-ink">
                {validatedCount} sur {ueCount}
              </p>
              <p className="text-[13px] leading-[19px] text-muted">UE à 10/20 ou plus</p>
            </div>
            <BandDivider />
            <div className="flex min-w-0 flex-1 flex-col gap-2">
              {data.attention ? (
                <>
                  <h2 className="text-sm leading-5 font-semibold text-ink">
                    Un cap à franchir en {data.attention.ueCode}
                  </h2>
                  <p className="text-xs leading-[17px] text-muted">
                    Il vous manque {formatPoints(data.attention.pointsMissing)} pour atteindre le
                    seuil de validation.
                  </p>
                  <Link
                    to={`/ue/${encodeURIComponent(data.attention.ueId)}#simulateur`}
                    className="w-fit text-xs leading-[17px] font-medium text-brand hover:underline"
                  >
                    Simuler ma prochaine note <span aria-hidden="true">→</span>
                  </Link>
                </>
              ) : (
                <>
                  <h2 className="text-sm leading-5 font-semibold text-ink">
                    Toutes vos UE sont au-dessus du seuil
                  </h2>
                  <p className="text-xs leading-[17px] text-muted">
                    Continuez ainsi : aucune UE n’est sous 10/20 pour l’instant.
                  </p>
                </>
              )}
            </div>
          </SummaryBand>

          <section aria-labelledby="ues-title" className="flex flex-col gap-4">
            <div className="flex flex-wrap items-baseline gap-2">
              <h2 id="ues-title" className="text-[17px] leading-[25px] font-semibold text-ink">
                Mes unités d’enseignement
              </h2>
              <div className="flex-1" />
              <p className="text-xs leading-[17px] text-muted">Seuil de validation : 10/20</p>
            </div>
            {ueCount === 0 ? (
              <EmptyState title="Aucune UE pour ce semestre" />
            ) : (
              <ul className="grid grid-cols-1 gap-4 min-[420px]:grid-cols-2 md:grid-cols-3 xl:grid-cols-6">
                {data.ueAverages.map((ue) => (
                  <li key={ue.id} className="flex">
                    <UeCard ue={ue} />
                  </li>
                ))}
              </ul>
            )}
            <p className="text-[11px] leading-4 text-muted">
              Statuts indicatifs sur les notes publiées, sous réserve de la décision du jury.
            </p>
          </section>

          <div className="flex flex-col gap-6 xl:flex-row">
            <section
              aria-labelledby="recent-title"
              className="flex w-full min-w-0 flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6 xl:w-[648px] xl:shrink-0"
            >
              <div className="flex items-baseline gap-2">
                <h2 id="recent-title" className="text-[17px] leading-[25px] font-semibold text-ink">
                  Dernières notes
                </h2>
                <div className="flex-1" />
                <Link
                  to="/notes"
                  className="text-xs leading-[17px] font-medium text-brand hover:underline"
                >
                  Toutes mes notes <span aria-hidden="true">→</span>
                </Link>
              </div>
              {data.recentGrades.length === 0 ? (
                <EmptyState variant="inline" title="Aucune note publiée pour l’instant." />
              ) : (
                <ul className="flex flex-col">
                  {data.recentGrades.map((grade) => (
                    <li key={grade.evaluationId} className="border-b border-line last:border-b-0">
                      <Link
                        to={`/ressources/${encodeURIComponent(grade.moduleId)}`}
                        className="flex items-center gap-3 rounded-lg py-3.5 hover:bg-canvas/60"
                      >
                        <span className="flex min-w-0 flex-1 flex-col gap-1">
                          <span className="truncate text-xs leading-[17px] font-medium text-ink">
                            {grade.moduleCode} · {grade.moduleTitle}
                          </span>
                          <span className="truncate text-[11px] leading-4 text-muted">
                            {grade.type} · {grade.evaluationTitle}
                          </span>
                        </span>
                        {grade.isNew ? <Statut kind="nouveau" /> : null}
                        <Note value={grade.grade.score} status={grade.grade.status} />
                        <span className="hidden w-12 text-right text-[11px] leading-4 text-muted min-[400px]:block">
                          {formatDayMonth(grade.date)}
                        </span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <section
              aria-labelledby="evolution-title"
              className="flex min-w-0 flex-1 flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
            >
              <h2
                id="evolution-title"
                className="text-[17px] leading-[25px] font-semibold text-ink"
              >
                Évolution de la moyenne
              </h2>
              <p className="text-xs leading-[17px] text-muted">Moyenne indicative du semestre</p>
              {data.evolution.length === 0 ? (
                <EmptyState
                  variant="inline"
                  title="La courbe apparaîtra après vos premières notes."
                />
              ) : (
                <EvolutionChart points={data.evolution} />
              )}
            </section>
          </div>
        </>
      )}

      <footer className="flex flex-col gap-1 text-[11px] leading-4 text-muted sm:flex-row">
        <p>Les moyennes évoluent à chaque nouvelle note publiée.</p>
        <div className="flex-1" />
        <p>Année universitaire {semester?.academicYear ?? data.semester.academicYear}</p>
      </footer>
    </Page>
  )
}
