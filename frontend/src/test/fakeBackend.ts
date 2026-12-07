import { vi } from 'vitest'
import { type ApiContract, createHttpApi } from '@evalio/shared'
import {
  jsonResponse,
  type MockBackendState,
  problemResponse,
  routeMockRequest,
} from '@evalio/shared/mock'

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

export const json = jsonResponse
export const problem = problemResponse

/**
 * Faux backend Spring : répond aux routes `/api/...` avec les données des maquettes, au format JSON réel.
 * Le front passe donc par le vrai client HTTP partagé (CSRF, ProblemDetail, 401).
 */
export function createFakeBackend({
  authenticated = true,
  casLogoutUrl = null as string | null,
} = {}): FakeBackend {
  const state: MockBackendState = { loggedIn: authenticated, casLogoutUrl }
  const overrides = new Map<string, Handler>()

  function route(url: URL, init: RequestInit): Response {
    return overrides.get(url.pathname)?.(url, init) ?? routeMockRequest(url, state)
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
      state.loggedIn = value
    },
    requests: () => fetch.mock.calls.map(([input]) => String(input)),
  }
}
