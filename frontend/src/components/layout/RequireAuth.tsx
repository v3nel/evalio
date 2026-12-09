import { Navigate, Outlet, useLocation } from 'react-router'
import { isStudentNotFound, isUnauthorized } from '@evalio/shared'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { PageSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { StudentNotLinked } from '@/components/layout/StudentNotLinked.tsx'
import { useMe } from '@/hooks/useMe.ts'

/** Garde des routes privées : `GET /api/me` sert de test « suis-je connecté ? » (VEN-283). */
export function RequireAuth() {
  const location = useLocation()
  const me = useMe()

  if (me.isPending) return <PageSkeleton />

  if (me.isError && isUnauthorized(me.error)) {
    return (
      <Navigate
        to="/connexion"
        replace
        state={{ from: `${location.pathname}${location.search}` }}
      />
    )
  }

  if (me.isError && isStudentNotFound(me.error)) return <StudentNotLinked />

  if (me.isError) {
    return (
      <main className="min-h-svh">
        <ErrorState
          error={me.error}
          message="Impossible de vérifier votre session pour le moment."
          onRetry={() => void me.refetch()}
          showHomeLink={false}
        />
      </main>
    )
  }

  return <Outlet />
}
