import { Link } from 'react-router'
import { formatDayMonthYear, type Semester } from '@evalio/shared'
import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { Page, PageHeading } from '@/components/layout/Page.tsx'
import { useSemester } from '@/hooks/useSemester.ts'
import { cn } from '@/lib/utils.ts'

function todayIso(): string {
  return new Date().toISOString().slice(0, 10)
}

function timing(semester: Semester): string {
  if (semester.isCurrent) return 'Semestre en cours'
  if (semester.startDate > todayIso()) return 'À venir · Pas encore de notes'
  return 'Terminé'
}

/** « Semestres » : absent de la maquette web, déduit de la feuille mobile « Choisir un semestre ». */
export default function SemestersPage() {
  const { semesters, semesterId, setSemesterId } = useSemester()

  return (
    <Page title="Semestres">
      <PageHeading
        title="Semestres"
        subtitle="Choisissez le semestre affiché dans Evalio. Les notes restent personnelles."
      />
      {semesters.length === 0 ? (
        <EmptyState title="Aucun semestre à afficher">
          Aucune inscription n’a été trouvée dans ScoDoc pour votre compte.
        </EmptyState>
      ) : (
        <ul className="grid gap-4 md:grid-cols-2" aria-label="Semestres suivis">
          {semesters.map((semester) => {
            const active = semester.id === semesterId
            return (
              <li key={semester.id}>
                <button
                  type="button"
                  onClick={() => setSemesterId(semester.id)}
                  aria-pressed={active}
                  className={cn(
                    'flex w-full flex-col items-start gap-1 rounded-lg border p-5 text-left transition-colors sm:p-6',
                    active
                      ? 'border-brand bg-brand-soft'
                      : 'border-line bg-surface hover:bg-canvas',
                  )}
                >
                  <span className="text-xs font-semibold text-muted">{semester.code}</span>
                  <span className="text-[17px] font-semibold text-ink">
                    {semester.label} · {semester.academicYear}
                  </span>
                  <span className="text-xs text-muted">
                    Du {formatDayMonthYear(semester.startDate)} au{' '}
                    {formatDayMonthYear(semester.endDate)}
                  </span>
                  <span
                    className={cn('mt-2 text-xs font-medium', active ? 'text-brand' : 'text-muted')}
                  >
                    {active ? `Semestre affiché ✓ · ${timing(semester)}` : timing(semester)}
                  </span>
                </button>
              </li>
            )
          })}
        </ul>
      )}
      <Link to="/" className="w-fit text-xs font-medium text-brand hover:underline">
        Retour au tableau de bord <span aria-hidden="true">→</span>
      </Link>
    </Page>
  )
}
