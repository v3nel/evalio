/** Chemins de l'API Evalio (même origine en production, proxy Vite en développement). */

/** Route publique qui (ré)émet le cookie `XSRF-TOKEN` (VEN-279). */
export const CSRF_PATH = '/api/auth/csrf'
/** Démarre le login CAS, puis revient sur `redirect` (VEN-280). */
export const CAS_LOGIN_PATH = '/api/auth/cas/login'
/** Déconnexion, 204 même sans session (VEN-282). */
export const LOGOUT_PATH = '/api/auth/logout'

/** En-tête de la réponse de logout qui porte l'URL de déconnexion CAS (VEN-282). */
export const CAS_LOGOUT_HEADER = 'X-Cas-Logout-Url'

/** Page du front affichée après un échec CAS : `/connexion?error=cas` (VEN-280). */
export const LOGIN_ROUTE = '/connexion'

const query = (params: Record<string, string>) => new URLSearchParams(params).toString()
const id = (value: string) => encodeURIComponent(value)

export const endpoints = {
  me: '/api/me',
  features: '/api/me/features',
  settings: '/api/me/settings',
  semesters: '/api/me/semesters',
  dashboard: (semesterId: string) => `/api/me/dashboard?${query({ semesterId })}`,
  ues: (semesterId: string) => `/api/me/ues?${query({ semesterId })}`,
  ue: (ueId: string) => `/api/me/ues/${id(ueId)}`,
  modules: (semesterId: string) => `/api/me/ressources?${query({ semesterId })}`,
  module: (moduleId: string) => `/api/me/ressources/${id(moduleId)}`,
  search: (q: string, semesterId: string) => `/api/me/search?${query({ q, semesterId })}`,
  export: '/api/me/export',
} as const

/**
 * Chemin interne sûr pour le paramètre `redirect` : le backend (RedirectValidator, VEN-280) refuse tout ce qui
 * ne commence pas par un seul `/` ou contient `\` ou `://`. On applique la même règle côté client pour ne
 * jamais provoquer de 400 `INVALID_REDIRECT`.
 */
export function safeRedirectPath(path: string | null | undefined): string {
  if (!path || !path.startsWith('/') || path.startsWith('//')) return '/'
  if (path.includes('\\') || path.includes('://')) return '/'
  if (path === LOGIN_ROUTE || path.startsWith(`${LOGIN_ROUTE}?`)) return '/'
  return path
}

/** URL de démarrage du login CAS, avec le chemin de retour validé. */
export function casLoginUrl(baseUrl: string, redirectPath?: string | null): string {
  return `${baseUrl}${CAS_LOGIN_PATH}?${query({ redirect: safeRedirectPath(redirectPath) })}`
}

/** N'accepte qu'une URL absolue http(s) pour la déconnexion CAS ; toute autre valeur est ignorée. */
export function safeExternalUrl(value: string | null | undefined): string | null {
  if (!value) return null
  try {
    const url = new URL(value)
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.toString() : null
  } catch {
    return null
  }
}
