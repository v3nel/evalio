import { createContext, type ReactNode, useContext, useEffect, useMemo, useState } from 'react'
import { useColorScheme } from 'react-native'
import type { UserSettings } from '@evalio/shared'
import { readItem, storageKeys, writeItem } from '@/services/storage'
import { type ColorScheme, colors, type ThemeColors } from '@/theme/tokens'

export type ThemePreference = UserSettings['theme']

interface ThemeContextValue {
  scheme: ColorScheme
  colors: ThemeColors
  preference: ThemePreference
  setPreference: (value: ThemePreference) => void
}

const ThemeContext = createContext<ThemeContextValue | undefined>(undefined)

function isPreference(value: string | null): value is ThemePreference {
  return value === 'light' || value === 'dark' || value === 'system'
}

/**
 * Thème clair (maquettes) par défaut, sombre en option. La préférence vient des paramètres du compte
 * (`PATCH /api/me/settings`) ; elle est aussi gardée sur l'appareil pour l'écran de connexion.
 */
export function ThemeProvider({
  children,
  initialPreference = 'system',
}: {
  children: ReactNode
  initialPreference?: ThemePreference
}) {
  const system = useColorScheme()
  const [preference, setPreferenceState] = useState<ThemePreference>(initialPreference)

  useEffect(() => {
    let cancelled = false
    void readItem(storageKeys.theme).then((stored) => {
      if (!cancelled && isPreference(stored)) setPreferenceState(stored)
    })
    return () => {
      cancelled = true
    }
  }, [])

  const value = useMemo<ThemeContextValue>(() => {
    const scheme: ColorScheme =
      preference === 'system' ? (system === 'dark' ? 'dark' : 'light') : preference
    return {
      scheme,
      colors: colors[scheme],
      preference,
      setPreference: (next) => {
        setPreferenceState(next)
        void writeItem(storageKeys.theme, next)
      },
    }
  }, [preference, system])

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
}

export function useTheme(): ThemeContextValue {
  const context = useContext(ThemeContext)
  if (!context) throw new Error('useTheme doit être utilisé dans ThemeProvider')
  return context
}
