import { Link } from 'react-router'
import { PublicShell } from '@/components/layout/PublicShell.tsx'
import { usePageTitle } from '@/hooks/usePageTitle.ts'

function NotFoundContent() {
  return (
    <div className="flex max-w-[400px] flex-col items-center gap-6 px-4 py-16 text-center">
      <p className="text-[11px] leading-4 font-semibold tracking-[1.2px] text-muted">ERREUR 404</p>
      <h1 className="text-[28px] leading-[41px] font-semibold text-ink sm:text-[32px] sm:leading-[46px]">
        Page introuvable
      </h1>
      <p className="text-[15px] leading-[22px] text-muted">
        Cette adresse ne correspond à aucune page Evalio. Vérifiez le lien ou revenez au tableau de
        bord.
      </p>
      <Link
        to="/"
        className="flex h-12 items-center justify-center rounded-lg bg-brand px-6 text-sm font-semibold text-white dark:text-surface"
      >
        Retour au tableau de bord
      </Link>
    </div>
  )
}

/** 404 (écran déduit). `embedded` : rendu dans le layout connecté (UE ou ressource introuvable). */
export default function NotFoundPage({ embedded = false }: { embedded?: boolean }) {
  usePageTitle('Page introuvable')
  if (embedded) {
    return (
      <div className="flex justify-center">
        <NotFoundContent />
      </div>
    )
  }
  return (
    <PublicShell>
      <NotFoundContent />
    </PublicShell>
  )
}
