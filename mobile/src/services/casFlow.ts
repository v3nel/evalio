import { CAS_LOGIN_PATH, casLoginUrl, CSRF_PATH, LOGIN_ROUTE, LOGOUT_PATH } from '@evalio/shared'

/**
 * Chemin de retour demandé au backend après le CAS. Le backend n'accepte que des chemins internes
 * (`RedirectValidator`, VEN-280) : un lien profond `evalio://auth` serait refusé (400 `INVALID_REDIRECT`).
 * La WebView intercepte donc le retour sur l'origine de l'API avant tout chargement.
 */
export const MOBILE_RETURN_PATH = '/'

/** Lien profond prévu si le backend accepte un jour un retour mobile (question ouverte de VEN-303). */
export const MOBILE_DEEP_LINK = 'evalio://auth'

export function mobileCasLoginUrl(baseUrl: string): string {
  return casLoginUrl(baseUrl, MOBILE_RETURN_PATH)
}

export type CasNavigation = 'continue' | 'success' | 'failure'

function parse(url: string): URL | null {
  try {
    return new URL(url)
  } catch {
    return null
  }
}

/**
 * Classe une navigation de la WebView de connexion :
 * - pages du serveur CAS, `/api/auth/cas/login`, `/login/cas?ticket=…` : on laisse charger ;
 * - `/connexion?error=cas` sur l'origine de l'API : ticket refusé ;
 * - tout autre chemin de l'origine de l'API (le `redirect` demandé) ou le lien profond : connecté.
 */
export function classifyCasNavigation(url: string, baseUrl: string): CasNavigation {
  if (url.startsWith(MOBILE_DEEP_LINK)) return 'success'
  const target = parse(url)
  const base = parse(baseUrl)
  if (!target || !base || target.origin !== base.origin) return 'continue'
  const path = target.pathname
  if (path === CAS_LOGIN_PATH || path === CSRF_PATH || path === LOGOUT_PATH) return 'continue'
  if (path === '/login/cas' || path.startsWith('/login/cas/')) return 'continue'
  if (path === LOGIN_ROUTE) return 'failure'
  return 'success'
}
