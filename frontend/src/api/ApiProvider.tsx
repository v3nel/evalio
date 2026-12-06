import type { ReactNode } from 'react'
import type { ApiContract } from '@evalio/shared'
import { defaultApi } from '@/api/client.ts'
import { ApiContext } from '@/api/context.ts'

interface ApiProviderProps {
  api?: ApiContract
  children: ReactNode
}

export function ApiProvider({ api = defaultApi, children }: ApiProviderProps) {
  return <ApiContext.Provider value={api}>{children}</ApiContext.Provider>
}
