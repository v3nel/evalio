import { ApiError, type ApiContract, type UserSettings } from '@evalio/shared'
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
import { isMockAuthenticated, setMockAuthenticated } from '@/api/mock/session.ts'

/** Latence simulée ; nulle dans les tests (`MODE === 'test'`). */
function delay(ms = 280): Promise<void> {
  const wait = import.meta.env.MODE === 'test' ? 0 : ms
  return new Promise((resolve) => {
    window.setTimeout(resolve, wait)
  })
}

function requireAuth(): void {
  if (!isMockAuthenticated()) {
    throw new ApiError(401, 'Authentification requise.', 'UNAUTHENTICATED')
  }
}

let settings: UserSettings = { ...MOCK_SETTINGS }

/** API en mémoire : données des maquettes Figma (Camille Martin, S1 2026-2027). Développement uniquement. */
export const mockApi: ApiContract = {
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
    setMockAuthenticated(true)
    return { redirectTo: redirectPath }
  },

  async logout() {
    await delay(120)
    setMockAuthenticated(false)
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
