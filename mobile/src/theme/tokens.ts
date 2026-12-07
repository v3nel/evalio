import { darkPalette, type GradeTone, palette, type PaletteToken } from '@evalio/shared'

export type ColorScheme = 'light' | 'dark'

export interface ThemeColors extends Record<PaletteToken, string> {
  /** Texte posé sur `primary` (boutons pleins). */
  onPrimary: string
  /** Voile derrière les feuilles du bas. */
  overlay: string
  /** Libellés inactifs de la barre d'onglets. */
  tabInactive: string
}

export const colors: Record<ColorScheme, ThemeColors> = {
  light: {
    ...palette,
    onPrimary: '#FFFFFF',
    overlay: 'rgba(32, 36, 44, 0.45)',
    tabInactive: palette.text,
  },
  dark: {
    ...darkPalette,
    onPrimary: darkPalette.bg,
    overlay: 'rgba(0, 0, 0, 0.6)',
    tabInactive: darkPalette.textMuted,
  },
}

/** Familles Inter chargées par `expo-font` (une famille par graisse : obligatoire sur Android). */
export const fonts = {
  regular: 'Inter_400Regular',
  medium: 'Inter_500Medium',
  semibold: 'Inter_600SemiBold',
  bold: 'Inter_700Bold',
} as const

/** Espacements relevés sur les maquettes mobiles (cadre 390 × 844). */
export const space = {
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  xxl: 32,
} as const

export const radius = {
  sm: 6,
  md: 8,
  lg: 12,
  xl: 16,
} as const

/** Cible tactile minimale (Apple HIG 44 pt, Material 48 dp). */
export const HIT_TARGET = 44

export function toneColors(c: ThemeColors, tone: GradeTone): { fg: string; bg: string } {
  switch (tone) {
    case 'good':
      return { fg: c.success, bg: c.successSoft }
    case 'warn':
      return { fg: c.warning, bg: c.warningSoft }
    case 'bad':
      return { fg: c.danger, bg: c.dangerSoft }
    default:
      return { fg: c.textMuted, bg: c.surface }
  }
}
