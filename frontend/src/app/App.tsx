import { BrowserRouter } from 'react-router'
import { ApiProvider } from '@/api/ApiProvider.tsx'
import { AppRoutes } from '@/app/AppRoutes.tsx'
import { QueryProvider } from '@/app/QueryProvider.tsx'
import { ThemeProvider } from '@/app/ThemeProvider.tsx'

function App() {
  return (
    <ThemeProvider>
      <ApiProvider>
        <QueryProvider>
          <BrowserRouter>
            <AppRoutes />
          </BrowserRouter>
        </QueryProvider>
      </ApiProvider>
    </ThemeProvider>
  )
}

export default App
