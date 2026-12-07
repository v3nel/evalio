import { ApiError } from '../errors'
import type { ApiContract, UserSettings } from '../types'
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
} from './data'

/** Stockage de la « session » mock : `sessionStorage` sur le web, mémoire sur mobile. */
export interface MockSession {
  isAuthenticated: () => boolean
  setAuthenticated: (value: boolean) => void
}

export interface MockApiOptions {
  session?: MockSession
  /**
   * Latence simulée (ms) pour un appel donné. Défaut : la valeur indicative de chaque appel. Les tests passent
   * `() => 0`.
   */
  latency?: (ms: number) => number
}

/** Session en mémoire (perdue au redémarrage) : défaut hors navigateur. */
export function createMemorySession(initial = false): MockSession {
  let authenticated = initial
  return {
    isAuthenticated: () => authenticated,
    setAuthenticated: (value) => {
      authenticated = value
    },
  }
}

/**
 * API en mémoire : données des maquettes Figma (Camille Martin, S1 2026-2027), partagée par le web
 * (`VITE_API_MODE=mock`) et le mobile (`EXPO_PUBLIC_API_MODE=mock`). Développement et démonstration
 * uniquement : aucune donnée réelle.
 */
export function createMockApi(options: MockApiOptions = {}): ApiContract {
  const session = options.session ?? createMemorySession()
  const latency = options.latency ?? ((ms: number) => ms)
  let settings: UserSettings = { ...MOCK_SETTINGS }

  function delay(ms = 280): Promise<void> {
    const wait = latency(ms)
    return new Promise((resolve) => {
      setTimeout(resolve, wait)
    })
  }

  function requireAuth(): void {
    if (!session.isAuthenticated()) {
      throw new ApiError(401, 'Authentification requise.', 'UNAUTHENTICATED')
    }
  }

  return {
    async getMe() {
      await delay(160)
      requireAuth()
      return MOCK_STUDENT
    },

    async getFeatures() {
      await delay(80)
      requireAuth()
      return { ...MOCK_FEATURES }
    },

    async loginWithCas(redirectPath = '/') {
      await delay(500)
      session.setAuthenticated(true)
      return { redirectTo: redirectPath }
    },

    async logout() {
      await delay(120)
      session.setAuthenticated(false)
      return { casLogoutUrl: null }
    },

    async getSettings() {
      await delay(120)
      requireAuth()
      return settings
    },

    async updateSettings(patch) {
      await delay(160)
      requireAuth()
      settings = { ...settings, ...patch }
      return settings
    },

    async getSemesters() {
      await delay()
      requireAuth()
      return MOCK_SEMESTERS
    },

    async getDashboard(semesterId) {
      await delay()
      requireAuth()
      return getDashboard(semesterId)
    },

    async getUes(semesterId) {
      await delay()
      requireAuth()
      return listUeSummaries(semesterId)
    },

    async getUe(ueId) {
      await delay()
      requireAuth()
      const ue = getUeDetail(ueId)
      if (!ue) throw new ApiError(404, 'UE introuvable', 'NOT_FOUND')
      return ue
    },

    async getModules(semesterId) {
      await delay()
      requireAuth()
      return listModuleSummaries(semesterId)
    },

    async getModule(moduleId) {
      await delay()
      requireAuth()
      const module = getModuleDetail(moduleId)
      if (!module) throw new ApiError(404, 'Ressource introuvable', 'NOT_FOUND')
      return module
    },

    async search(query, semesterId) {
      await delay(120)
      requireAuth()
      return searchCatalog(query, semesterId)
    },

    async exportData() {
      await delay(200)
      requireAuth()
      const payload = {
        generatedAt: new Date().toISOString(),
        profile: MOCK_STUDENT,
        settings,
        notice: 'Export de démonstration (mode mock) : aucune donnée réelle.',
      }
      return {
        blob: new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' }),
        filename: 'evalio-export-demo.json',
      }
    },
  }
}
