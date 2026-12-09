import { createHttpClient, type HttpClient, type HttpClientOptions } from './client'
import {
  CAS_LOGOUT_HEADER,
  casLoginUrl,
  endpoints,
  LOGOUT_PATH,
  safeExternalUrl,
} from './endpoints'
import type { ApiContract, ExportFile } from './types'

export interface HttpApiOptions extends HttpClientOptions {
  /** Client déjà construit (sinon créé à partir des autres options). */
  client?: HttpClient
  /**
   * Ouvre l'URL de login CAS. Web : `window.location.assign`. Mobile : navigateur in-app
   * (`expo-web-browser` par exemple). Si absent, `loginWithCas` se contente de renvoyer l'URL.
   */
  openLoginUrl?: (url: string) => void
}

const FILENAME = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i

function exportFilename(contentDisposition: string | null): string {
  const match = contentDisposition ? FILENAME.exec(contentDisposition) : null
  if (match?.[1]) return decodeURIComponent(match[1])
  return `evalio-export-${new Date().toISOString().slice(0, 10)}.json`
}

/** Implémentation de `ApiContract` sur l'API REST réelle. */
export function createHttpApi(options: HttpApiOptions = {}): ApiContract {
  const http = options.client ?? createHttpClient(options)

  return {
    getMe: () => http.get(endpoints.me),
    getFeatures: () => http.get(endpoints.features),
    async loginWithCas(redirectPath) {
      const url = casLoginUrl(http.baseUrl, redirectPath)
      options.openLoginUrl?.(url)
      return { redirectTo: url }
    },
    async logout() {
      const response = await http.raw(LOGOUT_PATH, { method: 'POST' })
      return { casLogoutUrl: safeExternalUrl(response.headers.get(CAS_LOGOUT_HEADER)) }
    },
    getSettings: () => http.get(endpoints.settings),
    updateSettings: (patch) => http.patch(endpoints.settings, patch),
    getSemesters: () => http.get(endpoints.semesters),
    getDashboard: (semesterId) => http.get(endpoints.dashboard(semesterId)),
    getUes: (semesterId) => http.get(endpoints.ues(semesterId)),
    getUe: (ueId) => http.get(endpoints.ue(ueId)),
    getModules: (semesterId) => http.get(endpoints.modules(semesterId)),
    getModule: (moduleId) => http.get(endpoints.module(moduleId)),
    search: (query, semesterId) => http.get(endpoints.search(query.trim(), semesterId)),
    async exportData(): Promise<ExportFile> {
      const response = await http.raw(endpoints.export)
      return {
        blob: await response.blob(),
        filename: exportFilename(response.headers.get('Content-Disposition')),
      }
    },
  }
}
