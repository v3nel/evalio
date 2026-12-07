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

/** Réponse JSON au format du backend Spring. */
export function jsonResponse(status: number, body?: unknown, headers: Record<string, string> = {}) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  })
}

/** Erreur ProblemDetail enrichie (`code`, `message`), comme `ApiExceptionHandler`. */
export function problemResponse(status: number, code: string, detail = code): Response {
  return jsonResponse(status, { status, code, detail, message: detail, title: code })
}

export interface MockBackendState {
  loggedIn: boolean
  /** Valeur de l'en-tête `X-Cas-Logout-Url` renvoyé par la déconnexion (`null` = CAS désactivé). */
  casLogoutUrl: string | null
}

/**
 * Routeur du faux backend des tests : répond aux routes `/api/...` avec les données des maquettes, au format
 * JSON réel, pour faire passer les écrans par le vrai client HTTP partagé (CSRF, ProblemDetail, 401).
 */
export function routeMockRequest(url: URL, state: MockBackendState): Response {
  const path = url.pathname
  const semesterId = url.searchParams.get('semesterId') ?? ''
  if (path === '/api/auth/csrf') return new Response(null, { status: 204 })
  if (path === '/api/auth/logout') {
    state.loggedIn = false
    return new Response(null, {
      status: 204,
      headers: state.casLogoutUrl ? { 'X-Cas-Logout-Url': state.casLogoutUrl } : {},
    })
  }
  if (!state.loggedIn) return problemResponse(401, 'UNAUTHENTICATED', 'Authentification requise.')

  if (path === '/api/me') return jsonResponse(200, MOCK_STUDENT)
  if (path === '/api/me/features') return jsonResponse(200, MOCK_FEATURES)
  if (path === '/api/me/settings') return jsonResponse(200, MOCK_SETTINGS)
  if (path === '/api/me/semesters') return jsonResponse(200, MOCK_SEMESTERS)
  if (path === '/api/me/dashboard') return jsonResponse(200, getDashboard(semesterId))
  if (path === '/api/me/ues') return jsonResponse(200, listUeSummaries(semesterId))
  if (path === '/api/me/ressources') return jsonResponse(200, listModuleSummaries(semesterId))
  if (path === '/api/me/search') {
    return jsonResponse(200, searchCatalog(url.searchParams.get('q') ?? '', semesterId))
  }
  const ue = /^\/api\/me\/ues\/([^/]+)$/.exec(path)
  if (ue) {
    const detail = getUeDetail(decodeURIComponent(ue[1]))
    return detail ? jsonResponse(200, detail) : problemResponse(404, 'NOT_FOUND')
  }
  const module = /^\/api\/me\/ressources\/([^/]+)$/.exec(path)
  if (module) {
    const detail = getModuleDetail(decodeURIComponent(module[1]))
    return detail ? jsonResponse(200, detail) : problemResponse(404, 'NOT_FOUND')
  }
  return problemResponse(404, 'NOT_FOUND')
}
