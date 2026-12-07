/**
 * Configuration publique de l'app, lue au build par Expo (`EXPO_PUBLIC_*`, voir `.env.example`).
 * Ces valeurs sont visibles dans le bundle : jamais de secret.
 */
export type ApiMode = 'mock' | 'http'

/** Origine de l'API, sans `/` final. */
export const API_BASE_URL = (process.env.EXPO_PUBLIC_API_URL ?? '').trim().replace(/\/+$/, '')

function resolveMode(raw: string | undefined, baseUrl: string): ApiMode {
  if (raw === 'mock' || raw === 'http') return raw
  return baseUrl ? 'http' : 'mock'
}

/** `mock` : données des maquettes en mémoire. `http` : API Spring réelle (CAS + cookie de session). */
export const API_MODE: ApiMode = resolveMode(process.env.EXPO_PUBLIC_API_MODE, API_BASE_URL)
