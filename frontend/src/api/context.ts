import { createContext, useContext } from 'react'
import type { ApiContract } from '@evalio/shared'
import { defaultApi } from '@/api/client.ts'

export const ApiContext = createContext<ApiContract>(defaultApi)

/** API courante (injectable dans les tests via `ApiProvider`). */
export function useApi(): ApiContract {
  return useContext(ApiContext)
}
