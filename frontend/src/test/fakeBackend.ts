import { vi } from 'vitest'
import { type ApiContract, createHttpApi } from '@evalio/shared'
import {
  getDashboard,
  getModuleDetail,
  getUeDetail,
  listModuleSummaries,
  listUeSummaries,
  MOCK_FEATURES,
  MOCK_SEMESTERS,
  MOCK_SETTINGS,
  MOCK_STUDENT,
  searchCatalog,
} from '@/api/mock/data.ts'

type Handler = (url: URL, init: RequestInit) => Response | undefined

export interface FakeBackend {
  api: ApiContract
  fetch: ReturnType<typeof vi.fn>
  openLoginUrl: ReturnType<typeof vi.fn>
  /** Remplace la réponse d'un chemin (`/api/me/dashboard`…) ; renvoyer `undefined` laisse la route normale. */
  override: (pathname: string, handler: Handler) => void
  setAuthenticated: (value: boolean) => void
  requests: () => string[]
}

export function json(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

export function problem(status: number, code: string, detail = code): Response {
  return json(status, { status, code, detail, message: detail, title: code })
}

/**
 * Faux backend Spring : répond aux routes `/api/...` avec les données des maquettes, au format JSON réel.
 * Le front passe donc par le vrai client HTTP partagé (CSRF, ProblemDetail, 401).
 */
export function createFakeBackend({
  authenticated = true,
  casLogoutUrl = null as string | null,
} = {}): FakeBackend {
  let loggedIn = authenticated
  const overrides = new Map<string, Handler>()

  function route(url: URL, init: RequestInit): Response {
    const override = overrides.get(url.pathname)?.(url, init)
    if (override) return override

    const path = url.pathname
    const semesterId = url.searchParams.get('semesterId') ?? ''
    if (path === '/api/auth/csrf') return new Response(null, { status: 204 })
    if (path === '/api/auth/logout') {
      loggedIn = false
      return new Response(null, {
        status: 204,
        headers: casLogoutUrl ? { 'X-Cas-Logout-Url': casLogoutUrl } : {},
      })
    }
    if (!loggedIn) return problem(401, 'UNAUTHENTICATED', 'Authentification requise.')

    if (path === '/api/me') return json(200, MOCK_STUDENT)
    if (path === '/api/me/features') return json(200, MOCK_FEATURES)
    if (path === '/api/me/settings') return json(200, MOCK_SETTINGS)
    if (path === '/api/me/semesters') return json(200, MOCK_SEMESTERS)
    if (path === '/api/me/dashboard') return json(200, getDashboard(semesterId))
    if (path === '/api/me/ues') return json(200, listUeSummaries(semesterId))
    if (path === '/api/me/ressources') return json(200, listModuleSummaries(semesterId))
    if (path === '/api/me/search') {
      return json(200, searchCatalog(url.searchParams.get('q') ?? '', semesterId))
    }
    const ue = /^\/api\/me\/ues\/([^/]+)$/.exec(path)
    if (ue) {
      const detail = getUeDetail(decodeURIComponent(ue[1]))
      return detail ? json(200, detail) : problem(404, 'NOT_FOUND')
    }
    const module = /^\/api\/me\/ressources\/([^/]+)$/.exec(path)
    if (module) {
      const detail = getModuleDetail(decodeURIComponent(module[1]))
      return detail ? json(200, detail) : problem(404, 'NOT_FOUND')
    }
    return problem(404, 'NOT_FOUND')
  }

  const fetch = vi.fn(async (input: string, init: RequestInit = {}) =>
    route(new URL(input, 'http://evalio.test'), init),
  )
  const openLoginUrl = vi.fn()
  const api = createHttpApi({ fetch, readCookie: () => 'csrf-token', openLoginUrl })

  return {
    api,
    fetch,
    openLoginUrl,
    override: (pathname, handler) => overrides.set(pathname, handler),
    setAuthenticated: (value) => {
      loggedIn = value
    },
    requests: () => fetch.mock.calls.map(([input]) => String(input)),
  }
}
