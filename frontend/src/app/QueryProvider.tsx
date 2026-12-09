import { QueryClientProvider, type QueryClient } from '@tanstack/react-query'
import { type ReactNode, useState } from 'react'
import { createQueryClient } from '@/app/queryClient.ts'

interface QueryProviderProps {
  children: ReactNode
  client?: QueryClient
}

export function QueryProvider({ children, client: provided }: QueryProviderProps) {
  const [client] = useState(() => provided ?? createQueryClient())
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>
}
