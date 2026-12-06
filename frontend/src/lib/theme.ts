import { createContext, useContext } from 'react'

/** Préférence enregistrée (identique à `UserSettings.theme`). */
export type ThemePreference = 'light' | 'dark' | 'system'
/** Thème réellement appliqué. */
export type Theme = 'light' | 'dark'

export interface ThemeContextValue {
  preference: ThemePreference
  theme: Theme
  setPreference: (preference: ThemePreference) => void
  toggleTheme: () => void
}

export const THEME_STORAGE_KEY = 'theme'

export function prefersDark(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    ? window.matchMedia('(prefers-color-scheme: dark)').matches
    : false
}

export function getInitialPreference(): ThemePreference {
  if (typeof window === 'undefined') return 'system'
  const stored = window.localStorage.getItem(THEME_STORAGE_KEY)
  return stored === 'light' || stored === 'dark' ? stored : 'system'
}

export function resolveTheme(preference: ThemePreference): Theme {
  if (preference === 'system') return prefersDark() ? 'dark' : 'light'
  return preference
}

export const ThemeContext = createContext<ThemeContextValue | undefined>(undefined)

export function useTheme(): ThemeContextValue {
  const context = useContext(ThemeContext)
  if (!context) {
    throw new Error('useTheme must be used within a ThemeProvider')
  }
  return context
}
