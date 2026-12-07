import type { ApiContract } from '@evalio/shared'
import { createMockApi } from '@evalio/shared/mock'
import { isMockAuthenticated, setMockAuthenticated } from '@/api/mock/session.ts'

/**
 * API en mémoire du paquet partagé (données des maquettes Figma), session dans `sessionStorage`.
 * Latence simulée nulle dans les tests (`MODE === 'test'`). Développement uniquement : l'annotation
 * `@__PURE__` permet au bundler d'écarter le mock du build `http`.
 */
export const mockApi: ApiContract = /* @__PURE__ */ createMockApi({
  session: { isAuthenticated: isMockAuthenticated, setAuthenticated: setMockAuthenticated },
  latency: (ms) => (import.meta.env.MODE === 'test' ? 0 : ms),
})
