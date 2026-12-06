import { Link } from 'react-router'
import { PublicShell } from '@/components/layout/PublicShell.tsx'
import { usePageTitle } from '@/hooks/usePageTitle.ts'

/** « Protection des données » (écran déduit). */
export default function PrivacyPage() {
  usePageTitle('Protection des données')
  return (
    <PublicShell center={false}>
      <article className="flex w-full max-w-2xl flex-col gap-5">
        <p className="text-[11px] leading-4 font-semibold tracking-[1.2px] text-muted">RGPD</p>
        <h1 className="text-[28px] leading-[41px] font-semibold text-ink sm:text-[32px] sm:leading-[46px]">
          Protection des données
        </h1>
        <p className="text-[15px] leading-[22px] text-muted">
          Les notes sont des données personnelles. Evalio n’affiche que les vôtres, à partir de la
          session ouverte via l’ENT (CAS). L’identité n’est jamais passée dans l’URL.
        </p>
        <h2 className="text-[17px] leading-[25px] font-semibold text-ink">Source et calculs</h2>
        <p className="text-[15px] leading-[22px] text-muted">
          Les notes proviennent de ScoDoc. Une absence non justifiée compte comme 0/20 ; les
          absences justifiées et les évaluations en attente sont exclues du calcul. Les moyennes de
          promotion ne sont affichées qu’à partir de 5 étudiants.
        </p>
        <h2 className="text-[17px] leading-[25px] font-semibold text-ink">Vos droits</h2>
        <p className="text-[15px] leading-[22px] text-muted">
          Depuis la page Paramètres, vous pouvez télécharger l’ensemble des données qu’Evalio
          détient sur vous (droit d’accès et de portabilité). Les données d’une année universitaire
          sont purgées le 20 août qui suit sa fin.
        </p>
        <p className="text-[15px] leading-[22px] text-muted">
          Evalio ne conserve jamais votre mot de passe ENT. Projet étudiant non officiel, distinct
          des services de l’Université de Montpellier.
        </p>
        <Link to="/connexion" className="w-fit text-sm font-medium text-brand hover:underline">
          <span aria-hidden="true">←</span> Retour à la connexion
        </Link>
      </article>
    </PublicShell>
  )
}
