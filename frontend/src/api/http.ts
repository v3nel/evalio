import { API_BASE_URL } from '@/api/config.ts'
import { ApiError } from '@/api/errors.ts'

/** Cookie déposé par Spring Security (`csrf.spa()`), lisible en JS. */
export const XSRF_COOKIE = 'XSRF-TOKEN'
/** En-tête dans lequel le jeton CSRF doit être recopié sur les requêtes qui modifient l'état. */
export const XSRF_HEADER = 'X-XSRF-TOKEN'
/** Route publique qui (ré)émet le cookie `XSRF-TOKEN`. */
export const CSRF_PATH = '/api/auth/csrf'

const UNSAFE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

export function readCookie(name: string): string | null {
  const prefix = `${name}=`
  for (const part of document.cookie.split(';')) {
    const cookie = part.trim()
    if (cookie.startsWith(prefix)) {
      return decodeURIComponent(cookie.slice(prefix.length))
    }
  }
  return null
}

let pendingCsrfRequest: Promise<void> | null = null

/** Appelle `GET /api/auth/csrf` pour obtenir le cookie ; les appels concurrents partagent la même requête. */
function refreshCsrfCookie(): Promise<void> {
  pendingCsrfRequest ??= fetch(`${API_BASE_URL}${CSRF_PATH}`, { credentials: 'include' })
    .then(() => undefined)
    .finally(() => {
      pendingCsrfRequest = null
    })
  return pendingCsrfRequest
}

async function csrfToken(): Promise<string | null> {
  const existing = readCookie(XSRF_COOKIE)
  if (existing) return existing
  await refreshCsrfCookie()
  return readCookie(XSRF_COOKIE)
}

async function parseBody(response: Response): Promise<unknown> {
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text) as unknown
  } catch {
    return text
  }
}

function stringField(body: unknown, field: string): string | undefined {
  if (body && typeof body === 'object' && field in body) {
    const value = (body as Record<string, unknown>)[field]
    if (typeof value === 'string') return value
  }
  return undefined
}

async function send(path: string, init: RequestInit, method: string): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (UNSAFE_METHODS.has(method)) {
    const token = await csrfToken()
    if (token) headers.set(XSRF_HEADER, token)
  }

  return fetch(`${API_BASE_URL}${path}`, {
    ...init,
    method,
    headers,
    credentials: 'include',
  })
}

export async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method ?? 'GET').toUpperCase()

  const response = await send(path, init, method)
  const body = await parseBody(response)

  if (!response.ok) {
    throw new ApiError(
      response.status,
      stringField(body, 'message') ?? response.statusText,
      stringField(body, 'code'),
    )
  }

  return body as T
}

export const http = {
  get: <T>(path: string) => apiFetch<T>(path),
  post: <T>(path: string, body?: unknown) =>
    apiFetch<T>(path, {
      method: 'POST',
      body: body === undefined ? undefined : JSON.stringify(body),
    }),
  patch: <T>(path: string, body: unknown) =>
    apiFetch<T>(path, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  delete: <T>(path: string) => apiFetch<T>(path, { method: 'DELETE' }),
}
