import { useState } from 'react'
import { Navigate, useLocation, useNavigate, useSearchParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { CAS_LOGIN_PATH, safeRedirectPath } from '@evalio/shared'
import { useApi } from '@/api/index.ts'
import { PublicShell } from '@/components/layout/PublicShell.tsx'
import { useMe } from '@/hooks/useMe.ts'
import { usePageTitle } from '@/hooks/usePageTitle.ts'

interface LoginState {
  from?: string
  reason?: 'expired' | 'logout'
}

const ERROR_MESSAGES: Record<string, string> = {
  cas: 'La connexion avec l’ENT a échoué. Réessayez ; si le problème persiste, contactez la scolarité.',
}

/** Figma « 01 · Connexion » (web). */
export default function LoginPage() {
  usePageTitle('Connexion')
  const api = useApi()
  const me = useMe()
  const navigate = useNavigate()
  const location = useLocation()
  const [params] = useSearchParams()
  const queryClient = useQueryClient()
  const [pending, setPending] = useState(false)
  const [localError, setLocalError] = useState<string | null>(null)

  const state = (location.state ?? {}) as LoginState
  const from = safeRedirectPath(state.from)
  const errorParam = params.get('error')
  const error =
    localError ?? (errorParam ? (ERROR_MESSAGES[errorParam] ?? ERROR_MESSAGES.cas) : null)
  const info =
    state.reason === 'expired'
      ? 'Votre session a expiré. Reconnectez-vous pour continuer.'
      : state.reason === 'logout'
        ? 'Vous êtes déconnecté·e d’Evalio.'
        : null

  if (me.data) {
    return <Navigate to={from} replace />
  }

  async function handleLogin() {
    setLocalError(null)
    setPending(true)
    try {
      const result = await api.loginWithCas(from)
      // En HTTP, la page part vers le CAS : le bouton reste en attente jusqu'au changement de page.
      if (result.redirectTo.includes(CAS_LOGIN_PATH)) return
      // Mock : la session est ouverte en mémoire, on revient dans l'application.
      await queryClient.invalidateQueries()
      navigate(result.redirectTo, { replace: true })
    } catch {
      setLocalError('La connexion avec l’ENT a échoué. Réessayez.')
      setPending(false)
    }
  }

  return (
    <PublicShell>
      <div className="flex w-full max-w-[400px] flex-col gap-6">
        <p className="text-[11px] leading-4 font-semibold tracking-[1.2px] text-muted">
          VOTRE PARCOURS, EN CLAIR
        </p>
        <h1 className="text-[28px] leading-[41px] font-semibold text-ink sm:text-[32px] sm:leading-[46px]">
          Bienvenue sur Evalio
        </h1>
        <p className="text-[15px] leading-[22px] text-muted">
          Vos notes, vos UE et votre progression.
          <br />
          Tout votre semestre au même endroit.
        </p>

        {error ? (
          <p
            role="alert"
            className="rounded-lg border border-bad/30 bg-bad-soft px-3 py-2 text-[13px] leading-[19px] text-bad"
          >
            {error}
          </p>
        ) : null}
        {info && !error ? (
          <p
            role="status"
            className="rounded-lg bg-brand-soft px-3 py-2 text-[13px] leading-[19px] text-brand"
          >
            {info}
          </p>
        ) : null}

        <button
          type="button"
          onClick={() => void handleLogin()}
          disabled={pending}
          aria-busy={pending}
          className="flex h-12 w-full items-center justify-center gap-3 rounded-lg bg-ent p-3 text-sm leading-5 font-semibold text-white transition-colors hover:bg-ent-hover disabled:opacity-70"
        >
          {pending ? 'Redirection vers l’ENT…' : 'Se connecter avec l’ENT'}
          {pending ? null : (
            <span aria-hidden="true" className="text-lg leading-[26px] font-normal">
              →
            </span>
          )}
        </button>
        <p className="text-xs leading-[17px] text-muted">
          Utilisez vos identifiants universitaires. Vous serez redirigé vers le service
          d’authentification CAS.
        </p>
        <div className="h-px w-full bg-line" aria-hidden="true" />
        <div className="flex flex-col gap-2 text-xs leading-[17px]">
          <h2 className="font-medium text-ink">Vos données restent personnelles.</h2>
          <p className="text-muted">
            L’accès à vos notes est sécurisé. Evalio ne conserve jamais votre mot de passe ENT.
          </p>
        </div>
      </div>
    </PublicShell>
  )
}
