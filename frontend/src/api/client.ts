import { type ApiContract, createHttpApi } from '@evalio/shared'
import { API_BASE_URL } from '@/api/config.ts'
import { mockApi } from '@/api/mock/api.ts'
import { browser } from '@/lib/browser.ts'

/** Client HTTP réel : session par cookie, CSRF `XSRF-TOKEN` → `X-XSRF-TOKEN`, redirection CAS pleine page. */
export function createBrowserApi(): ApiContract {
  return createHttpApi({
    baseUrl: API_BASE_URL,
    openLoginUrl: (url) => browser.assign(url),
  })
}

/** API par défaut de l'application. En production (`http`), le mock n'est pas inclus dans le bundle. */
export const defaultApi: ApiContract = __API_MODE__ === 'mock' ? mockApi : createBrowserApi()
