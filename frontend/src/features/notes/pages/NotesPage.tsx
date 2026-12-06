import type { ModuleSummary } from '@evalio/shared'
import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { ContentSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { Page, PageHeading } from '@/components/layout/Page.tsx'
import { ModuleTable } from '@/components/ModuleTable.tsx'
import { NoSemester } from '@/features/semesters/components/NoSemester.tsx'
import { useModules } from '@/hooks/useGrades.ts'
import { useSemester } from '@/hooks/useSemester.ts'

function ModuleSection({ title, modules }: { title: string; modules: ModuleSummary[] }) {
  const id = `section-${title.toLowerCase().replace(/[^a-z]+/g, '-')}`
  return (
    <section
      aria-labelledby={id}
      className="flex flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
    >
      <h2 id={id} className="text-[17px] leading-[25px] font-semibold text-ink">
        {title}
      </h2>
      {modules.length === 0 ? (
        <EmptyState
          variant="inline"
          title={`Aucune ${title === 'SAÉs' ? 'SAÉ' : 'ressource'} ce semestre.`}
        />
      ) : (
        <ModuleTable modules={modules} caption={title} />
      )}
    </section>
  )
}

/** « Mes notes » : écran absent de Figma, déduit du tableau de l'écran Détail d'une UE. */
export default function NotesPage() {
  const { semester, semesterId } = useSemester()
  const query = useModules(semesterId)

  if (!semesterId) return <NoSemester title="Mes notes" />
  if (query.isPending) return <ContentSkeleton label="Chargement de vos notes…" />
  if (query.isError) return <ErrorState error={query.error} onRetry={() => void query.refetch()} />

  const ressources = query.data.filter((module) => module.kind === 'RESSOURCE')
  const saes = query.data.filter((module) => module.kind === 'SAE')

  return (
    <Page title="Mes notes">
      <PageHeading
        title="Mes notes"
        subtitle={`Ressources et SAÉs du ${semester?.label ?? 'semestre'} · ${semester?.academicYear ?? ''}`}
      />
      {query.data.length === 0 ? (
        <EmptyState title="Aucune note publiée pour ce semestre">
          Vos ressources et SAÉs apparaîtront ici dès la publication des premières notes dans
          ScoDoc.
        </EmptyState>
      ) : (
        <>
          <ModuleSection title="Ressources" modules={ressources} />
          <ModuleSection title="SAÉs" modules={saes} />
        </>
      )}
    </Page>
  )
}
