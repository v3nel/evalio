import { QueryClient } from '@tanstack/react-query'
import { isApiError } from '@evalio/shared'

/** Pas de nouvel essai sur une erreur 4xx (401, 404…) : seulement réseau et 5xx, une fois (comme le web). */
function shouldRetry(failureCount: number, error: unknown): boolean {
  if (isApiError(error) && error.status >= 400 && error.status < 500) return false
  return failureCount < 1
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        retry: shouldRetry,
        // Les tests (et l'app hors ligne) ne doivent pas attendre un délai exponentiel.
        retryDelay: process.env.NODE_ENV === 'test' ? 0 : 1000,
      },
      mutations: { retry: false },
    },
  })
}
