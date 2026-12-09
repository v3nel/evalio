import { QueryClient } from '@tanstack/react-query'
import { isApiError } from '@evalio/shared'

/** Pas de nouvel essai automatique sur une erreur 4xx (401, 404…) : seulement réseau et 5xx, une fois. */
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
        refetchOnWindowFocus: false,
      },
      mutations: { retry: false },
    },
  })
}
