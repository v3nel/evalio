import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { Logo } from '@/components/Logo.tsx'

/** Mise en page des écrans publics (Figma « 01 · Connexion ») : en-tête, contenu centré, pied de page. */
export function PublicShell({
  children,
  center = true,
}: {
  children: ReactNode
  center?: boolean
}) {
  return (
    <div className="flex min-h-svh flex-col bg-surface px-6 py-8 sm:px-12 sm:py-10">
      <header className="flex items-center gap-4">
        <Link to="/" aria-label="Evalio, accueil">
          <Logo />
        </Link>
        <div className="flex-1" />
        <p className="text-[13px] leading-[19px] font-medium text-muted">IUT Montpellier-Sète</p>
      </header>

      <main
        id="contenu"
        className={
          center
            ? 'flex flex-1 flex-col items-center justify-center py-12'
            : 'flex flex-1 flex-col items-center py-12'
        }
      >
        {children}
      </main>

      <footer className="flex flex-col gap-2 text-xs leading-[17px] sm:flex-row sm:items-start">
        <p className="text-muted">BUT Informatique · Université de Montpellier</p>
        <div className="hidden flex-1 sm:block" />
        <Link to="/confidentialite" className="font-medium text-brand hover:underline">
          Protection des données
        </Link>
      </footer>
    </div>
  )
}
