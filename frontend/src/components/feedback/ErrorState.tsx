import { Link } from 'react-router'
import { isApiError } from '@evalio/shared'
import { Button } from '@/components/ui/button.tsx'

interface ErrorStateProps {
  title?: string
  message?: string
  error?: unknown
  onRetry?: () => void
  /** Affiche le lien « Retour au tableau de bord » (masqué sur le tableau de bord lui-même). */
  showHomeLink?: boolean
}

function describe(error: unknown): string | undefined {
  if (!isApiError(error)) return undefined
  if (error.code === 'NETWORK')
    return 'Le serveur Evalio est injoignable. Vérifiez votre connexion.'
  if (error.code === 'RATE_LIMITED')
    return 'Trop de requêtes en peu de temps. Patientez un instant.'
  if (error.status >= 500) return 'Le serveur a rencontré un problème. Réessayez dans un instant.'
  return undefined
}

/** État d'erreur d'un écran de données, avec nouvel essai. */
export function ErrorState({
  title = 'Une erreur est survenue',
  message,
  error,
  onRetry,
  showHomeLink = true,
}: ErrorStateProps) {
  const text =
    message ??
    describe(error) ??
    'Impossible de charger vos notes pour le moment. Réessayez dans un instant.'
  return (
    <div
      role="alert"
      className="flex min-h-[50vh] flex-col items-center justify-center gap-4 px-6 py-12 text-center"
    >
      <p className="text-[11px] leading-4 font-semibold tracking-[1.2px] text-muted">EVALIO</p>
      <h1 className="text-2xl leading-9 font-semibold text-ink sm:text-[28px] sm:leading-[41px]">
        {title}
      </h1>
      <p className="max-w-md text-[15px] leading-[22px] text-muted">{text}</p>
      <div className="flex flex-wrap justify-center gap-3">
        {onRetry ? (
          <Button type="button" onClick={onRetry}>
            Réessayer
          </Button>
        ) : null}
        {showHomeLink ? (
          <Button asChild variant="outline">
            <Link to="/">Retour au tableau de bord</Link>
          </Button>
        ) : null}
      </div>
    </div>
  )
}
