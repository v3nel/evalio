import { Link } from 'react-router'
import { EmptyState } from '@/components/feedback/EmptyState.tsx'
import { Page, PageHeading } from '@/components/layout/Page.tsx'

/** Aucun semestre suivi (nouvel inscrit, ou `GET /api/me/semesters` renvoie `[]`). */
export function NoSemester({ title }: { title: string }) {
  return (
    <Page title={title}>
      <PageHeading title={title} />
      <EmptyState
        title="Aucun semestre à afficher"
        action={
          <Link to="/parametres" className="text-xs font-medium text-brand hover:underline">
            Voir mon profil <span aria-hidden="true">→</span>
          </Link>
        }
      >
        Evalio n’a trouvé aucune inscription à un semestre dans ScoDoc pour votre compte. Les notes
        apparaîtront ici après la prochaine synchronisation.
      </EmptyState>
    </Page>
  )
}
