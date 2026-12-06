import { QueryClient } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import type { ApiContract } from '@evalio/shared'
import { ApiProvider } from '@/api/ApiProvider.tsx'
import { AppRoutes } from '@/app/AppRoutes.tsx'
import { QueryProvider } from '@/app/QueryProvider.tsx'
import { ThemeProvider } from '@/app/ThemeProvider.tsx'

/** Monte l'application complète (routes réelles) sur une URL, avec une API injectée. */
export function renderApp(api: ApiContract, route = '/') {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity }, mutations: { retry: false } },
  })
  return render(
    <ThemeProvider>
      <ApiProvider api={api}>
        <QueryProvider client={client}>
          <MemoryRouter initialEntries={[route]}>
            <AppRoutes />
          </MemoryRouter>
        </QueryProvider>
      </ApiProvider>
    </ThemeProvider>,
  )
}
