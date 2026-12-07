import type { ReactElement } from 'react'
import { render } from '@testing-library/react-native'
import { SafeAreaProvider } from 'react-native-safe-area-context'
import { ThemeProvider, type ThemePreference } from '@/theme/ThemeProvider'

const metrics = {
  frame: { x: 0, y: 0, width: 390, height: 844 },
  insets: { top: 47, left: 0, right: 0, bottom: 34 },
}

/** Rendu d'un composant isolé avec thème et zones sûres (390 × 844, cadre des maquettes). */
export async function renderWithTheme(ui: ReactElement, preference: ThemePreference = 'light') {
  return render(
    <SafeAreaProvider initialMetrics={metrics}>
      <ThemeProvider initialPreference={preference}>{ui}</ThemeProvider>
    </SafeAreaProvider>,
  )
}

export { metrics as safeAreaMetrics }
