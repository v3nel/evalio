import { createContext, useContext } from 'react'
import { type ApiContract, createHttpApi, type FetchLike } from '@evalio/shared'
import { API_BASE_URL, type ApiMode } from '@/config'
import { createCookieFetch, createCookieJar, type CookieJar } from '@/services/cookies'

/** Dépendances de l'app, injectables dans les tests (faux backend HTTP, jar de cookies factice). */
export interface AppServices {
  mode: ApiMode
  api: ApiContract
  baseUrl: string
  /** `null` en mode mock. */
  cookies: CookieJar | null
}

export function createHttpServices(
  baseUrl: string,
  cookies: CookieJar,
  baseFetch?: FetchLike,
): AppServices {
  const api = createHttpApi({
    baseUrl,
    fetch: createCookieFetch(cookies, baseFetch),
    readCookie: cookies.read,
    credentials: 'include',
  })
  return { mode: 'http', api, baseUrl, cookies }
}

/**
 * Services mock, chargés à la demande : en mode `http`, la condition de `getDefaultServices` est évaluée au
 * build (variables `EXPO_PUBLIC_*` inlinées) et Metro n'embarque pas les données de démonstration.
 */
export function createMockServices(): AppServices {
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const mock = require('@evalio/shared/mock') as typeof import('@evalio/shared/mock')
  const api = mock.createMockApi({
    session: mock.createMemorySession(),
    latency: (ms) => (process.env.NODE_ENV === 'test' ? 0 : ms),
  })
  return { mode: 'mock', api, baseUrl: '', cookies: null }
}

let defaultServices: AppServices | undefined

/** Services de l'app, créés à la première utilisation selon `EXPO_PUBLIC_API_MODE`. */
export function getDefaultServices(): AppServices {
  if (defaultServices) return defaultServices
  // Expression écrite en clair (pas via API_MODE) pour que le build la réduise à une constante.
  if (
    process.env.EXPO_PUBLIC_API_MODE === 'mock' ||
    (process.env.EXPO_PUBLIC_API_MODE !== 'http' && !process.env.EXPO_PUBLIC_API_URL)
  ) {
    defaultServices = createMockServices()
  } else {
    defaultServices = createHttpServices(API_BASE_URL, createCookieJar(API_BASE_URL))
  }
  return defaultServices
}

/** Tests : remplace les services utilisés par le layout racine. */
export function setDefaultServices(services: AppServices | undefined): void {
  defaultServices = services
}

export const ServicesContext = createContext<AppServices | undefined>(undefined)

export function useServices(): AppServices {
  const services = useContext(ServicesContext)
  if (!services) throw new Error('useServices doit être utilisé dans AppProviders')
  return services
}

export function useApi(): ApiContract {
  return useServices().api
}
