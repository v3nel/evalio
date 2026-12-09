import { useLogout } from '@/hooks/useLogout.ts'
import { usePageTitle } from '@/hooks/usePageTitle.ts'
import { Button } from '@/components/ui/button.tsx'
import { PublicShell } from '@/components/layout/PublicShell.tsx'

/** Compte ENT valide mais sans dossier ScoDoc rattaché (`STUDENT_NOT_FOUND`). Écran déduit. */
export function StudentNotLinked() {
  usePageTitle('Compte non rattaché')
  const logout = useLogout()
  return (
    <PublicShell>
      <div className="flex w-full max-w-[400px] flex-col gap-6" role="alert">
        <p className="text-[11px] leading-4 font-semibold tracking-[1.2px] text-muted">
          COMPTE NON RATTACHÉ
        </p>
        <h1 className="text-[28px] leading-[41px] font-semibold text-ink">
          Aucun dossier étudiant trouvé
        </h1>
        <p className="text-[15px] leading-[22px] text-muted">
          Votre connexion ENT a réussi, mais aucun dossier ScoDoc du BUT Informatique ne correspond
          à votre compte. Si vous êtes inscrit·e, contactez la scolarité de l’IUT.
        </p>
        <Button
          type="button"
          variant="outline"
          size="lg"
          onClick={() => logout.mutate()}
          disabled={logout.isPending}
        >
          {logout.isPending ? 'Déconnexion…' : 'Se déconnecter'}
        </Button>
      </div>
    </PublicShell>
  )
}
