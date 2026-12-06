import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { ContentSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { Page, PageHeading } from '@/components/layout/Page.tsx'
import { UeCard } from '@/components/UeCard.tsx'
import { NoSemester } from '@/features/semesters/components/NoSemester.tsx'
import { useUes } from '@/hooks/useGrades.ts'
import { useSemester } from '@/hooks/useSemester.ts'

/** « UE » : écran absent de Figma, déduit de la grille de cartes du tableau de bord. */
export default function UesPage() {
  const { semester, semesterId } = useSemester()
  const query = useUes(semesterId)

  if (!semesterId) return <NoSemester title="Unités d’enseignement" />
  if (query.isPending) return <ContentSkeleton label="Chargement des UE…" />
  if (query.isError) return <ErrorState error={query.error} onRetry={() => void query.refetch()} />

  return (
    <Page title="Unités d’enseignement">
      <PageHeading
        title="Unités d’enseignement"
        subtitle={[semester?.label, semester?.academicYear].filter(Boolean).join(' · ')}
        aside={<p className="text-xs text-muted sm:pt-3">Seuil de validation : 10/20</p>}
      />
      {query.data.length === 0 ? (
        <EmptyState title="Aucune UE pour ce semestre">
          Les unités d’enseignement apparaîtront après la prochaine synchronisation avec ScoDoc.
        </EmptyState>
      ) : (
        <ul className="grid grid-cols-1 gap-4 min-[420px]:grid-cols-2 md:grid-cols-3 xl:grid-cols-6">
          {query.data.map((ue) => (
            <li key={ue.id} className="flex">
              <UeCard ue={ue} />
            </li>
          ))}
        </ul>
      )}
      <p className="text-[11px] leading-4 text-muted">
        Statuts indicatifs sur les notes publiées, sous réserve de la décision du jury.
      </p>
    </Page>
  )
}
