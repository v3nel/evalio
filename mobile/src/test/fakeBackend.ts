import { routeMockRequest, type MockBackendState } from '@evalio/shared/mock'
import type { CookieJar } from '@/services/cookies'
import { type AppServices, createHttpServices } from '@/services/services'

type Handler = (url: URL, init: RequestInit) => Response | undefined

export const TEST_API = 'https://evalio.test'

export interface FakeBackend {
  services: AppServices
  fetch: jest.Mock<Promise<Response>, [string, RequestInit?]>
  cookies: CookieJar & { clear: jest.Mock }
  /** Remplace la réponse d'un chemin ; renvoyer `undefined` laisse la route normale. */
  override: (pathname: string, handler: Handler) => void
  setAuthenticated: (value: boolean) => void
  requests: () => string[]
}

/**
 * Faux backend Spring branché sur le **vrai** client HTTP partagé (`createHttpApi`) via un `fetch` injecté :
 * mêmes routes et formats JSON / ProblemDetail que l'API réelle, 401 sans session, CSRF.
 */
export function createFakeBackend({ authenticated = true } = {}): FakeBackend {
  const state: MockBackendState = { loggedIn: authenticated, casLogoutUrl: null }
  const overrides = new Map<string, Handler>()

  const fetch = jest.fn(async (input: string, init: RequestInit = {}) => {
    const url = new URL(input)
    return overrides.get(url.pathname)?.(url, init) ?? routeMockRequest(url, state)
  })

  const cookies = {
    read: (name: string) => (name === 'XSRF-TOKEN' ? 'jeton-csrf' : null),
    refresh: async () => undefined,
    remember: () => undefined,
    importFromWebView: async () => true,
    clear: jest.fn(async () => undefined),
  }

  const services = createHttpServices(TEST_API, cookies, fetch)

  return {
    services,
    fetch,
    cookies,
    override: (pathname, handler) => overrides.set(pathname, handler),
    setAuthenticated: (value) => {
      state.loggedIn = value
    },
    requests: () => fetch.mock.calls.map(([input]) => String(input)),
  }
}
