import { ApiError, apiErrorFromResponse } from './errors'
import { CSRF_PATH } from './endpoints'

/** Cookie déposé par Spring Security (`csrf.spa()`), lisible en JS. */
export const XSRF_COOKIE = 'XSRF-TOKEN'
/** En-tête dans lequel le jeton CSRF est recopié sur les requêtes qui modifient l'état. */
export const XSRF_HEADER = 'X-XSRF-TOKEN'

const UNSAFE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

export type FetchLike = (input: string, init?: RequestInit) => Promise<Response>
export type CookieReader = (name: string) => string | null

export interface HttpClientOptions {
  /**
   * Origine de l'API, sans `/` final. Vide (défaut) = même origine que la page : c'est le cas en production,
   * où Caddy sert le front et l'API sur le même domaine (VEN-297). Sur mobile : `https://evalio.example`.
   */
  baseUrl?: string
  /** Implémentation de `fetch` (injectable pour les tests ou React Native). Défaut : `globalThis.fetch`. */
  fetch?: FetchLike
  /**
   * Lecture d'un cookie par son nom. Web : `browserCookieReader` (défaut si `document` existe). React Native :
   * fournir un lecteur basé sur le gestionnaire de cookies natif, sinon les requêtes non sûres partent sans
   * jeton CSRF et le backend répond 403.
   */
  readCookie?: CookieReader
  /** Politique d'envoi des cookies de session. Défaut : `include`. */
  credentials?: RequestCredentials
  /** Appelé sur toute réponse 401 (session absente ou expirée), avant que l'erreur ne soit levée. */
  onUnauthorized?: (error: ApiError) => void
}

export interface RequestOptions {
  method?: string
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
}

export interface HttpClient {
  readonly baseUrl: string
  /** URL absolue (ou relative à la page si `baseUrl` est vide) d'un chemin d'API. */
  url: (path: string) => string
  request: <T>(path: string, options?: RequestOptions) => Promise<T>
  /** Comme `request`, mais renvoie la `Response` brute (téléchargements). */
  raw: (path: string, options?: RequestOptions) => Promise<Response>
  get: <T>(path: string, signal?: AbortSignal) => Promise<T>
  post: <T>(path: string, body?: unknown) => Promise<T>
  patch: <T>(path: string, body: unknown) => Promise<T>
  delete: <T>(path: string) => Promise<T>
}

/** Lit un cookie dans `document.cookie` ; renvoie `null` hors navigateur. */
export const browserCookieReader: CookieReader = (name) => {
  const doc = (globalThis as { document?: { cookie?: string } }).document
  if (!doc?.cookie) return null
  const prefix = `${name}=`
  for (const part of doc.cookie.split(';')) {
    const cookie = part.trim()
    if (cookie.startsWith(prefix)) {
      return decodeURIComponent(cookie.slice(prefix.length))
    }
  }
  return null
}

async function parseBody(response: Response): Promise<unknown> {
  if (response.status === 204) return null
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text) as unknown
  } catch {
    return text
  }
}

export function createHttpClient(options: HttpClientOptions = {}): HttpClient {
  const baseUrl = (options.baseUrl ?? '').replace(/\/+$/, '')
  const doFetch: FetchLike = options.fetch ?? ((input, init) => globalThis.fetch(input, init))
  const readCookie = options.readCookie ?? browserCookieReader
  const credentials = options.credentials ?? 'include'

  const url = (path: string) => `${baseUrl}${path}`

  let pendingCsrf: Promise<void> | null = null

  /** `GET /api/auth/csrf` (re)dépose le cookie ; les appels concurrents partagent la même requête. */
  function refreshCsrfCookie(): Promise<void> {
    pendingCsrf ??= doFetch(url(CSRF_PATH), { credentials })
      .then(() => undefined)
      .catch(() => undefined)
      .finally(() => {
        pendingCsrf = null
      })
    return pendingCsrf
  }

  async function csrfToken(forceRefresh: boolean): Promise<string | null> {
    if (!forceRefresh) {
      const existing = readCookie(XSRF_COOKIE)
      if (existing) return existing
    }
    await refreshCsrfCookie()
    return readCookie(XSRF_COOKIE)
  }

  async function send(path: string, init: RequestOptions, retryCsrf: boolean): Promise<Response> {
    const method = (init.method ?? 'GET').toUpperCase()
    const headers: Record<string, string> = { Accept: 'application/json', ...init.headers }
    let body: string | undefined
    if (init.body !== undefined) {
      body = JSON.stringify(init.body)
      headers['Content-Type'] ??= 'application/json'
    }
    const unsafe = UNSAFE_METHODS.has(method)
    if (unsafe) {
      const token = await csrfToken(!retryCsrf)
      if (token) headers[XSRF_HEADER] = token
    }

    let response: Response
    try {
      response = await doFetch(url(path), {
        method,
        headers,
        body,
        credentials,
        signal: init.signal,
      })
    } catch (cause) {
      if (cause instanceof Error && cause.name === 'AbortError') throw cause
      throw new ApiError(0, 'Impossible de joindre le serveur Evalio.', 'NETWORK', { cause })
    }

    // Jeton CSRF périmé (il change à la connexion) : on en redemande un et on rejoue une seule fois.
    if (unsafe && retryCsrf && response.status === 403) {
      const error = apiErrorFromResponse(
        response.status,
        response.statusText,
        await parseBody(response),
      )
      if (error.code === 'CSRF') return send(path, init, false)
      throw handleError(error)
    }
    return response
  }

  function handleError(error: ApiError): ApiError {
    if (error.status === 401) options.onUnauthorized?.(error)
    return error
  }

  async function raw(path: string, init: RequestOptions = {}): Promise<Response> {
    const response = await send(path, init, true)
    if (!response.ok) {
      throw handleError(
        apiErrorFromResponse(response.status, response.statusText, await parseBody(response)),
      )
    }
    return response
  }

  async function request<T>(path: string, init: RequestOptions = {}): Promise<T> {
    const response = await raw(path, init)
    return (await parseBody(response)) as T
  }

  return {
    baseUrl,
    url,
    raw,
    request,
    get: (path, signal) => request(path, { signal }),
    post: (path, body) => request(path, { method: 'POST', body }),
    patch: (path, body) => request(path, { method: 'PATCH', body }),
    delete: (path) => request(path, { method: 'DELETE' }),
  }
}
