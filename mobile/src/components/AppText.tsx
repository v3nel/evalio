import { StyleSheet, Text, type TextProps, type TextStyle } from 'react-native'
import { useTheme } from '@/theme/ThemeProvider'
import { fonts } from '@/theme/tokens'

/** Échelle typographique relevée sur les maquettes mobiles (Inter). */
const variants = {
  logo: { fontFamily: fonts.bold, fontSize: 26, lineHeight: 32 },
  hero: { fontFamily: fonts.semibold, fontSize: 32, lineHeight: 42 },
  title: { fontFamily: fonts.semibold, fontSize: 26, lineHeight: 34 },
  heading: { fontFamily: fonts.semibold, fontSize: 22, lineHeight: 30 },
  sheetTitle: { fontFamily: fonts.semibold, fontSize: 20, lineHeight: 28 },
  section: { fontFamily: fonts.semibold, fontSize: 19, lineHeight: 26 },
  bodyStrong: { fontFamily: fonts.medium, fontSize: 15, lineHeight: 21 },
  body: { fontFamily: fonts.regular, fontSize: 15, lineHeight: 22 },
  label: { fontFamily: fonts.medium, fontSize: 14, lineHeight: 20 },
  caption: { fontFamily: fonts.regular, fontSize: 13, lineHeight: 18 },
  small: { fontFamily: fonts.regular, fontSize: 12, lineHeight: 16 },
  button: { fontFamily: fonts.semibold, fontSize: 16, lineHeight: 22 },
} satisfies Record<string, TextStyle>

export type TextVariant = keyof typeof variants
export type TextTone = 'text' | 'muted' | 'primary' | 'success' | 'warning' | 'danger' | 'onPrimary'

export interface AppTextProps extends TextProps {
  variant?: TextVariant
  tone?: TextTone
}

/**
 * Texte de l'app : taille dynamique (Dynamic Type / taille de police Android) respectée, plafonnée à 2×
 * pour garder les grands chiffres lisibles.
 */
export function AppText({ variant = 'body', tone = 'text', style, ...props }: AppTextProps) {
  const { colors } = useTheme()
  const color = {
    text: colors.text,
    muted: colors.textMuted,
    primary: colors.primary,
    success: colors.success,
    warning: colors.warning,
    danger: colors.danger,
    onPrimary: colors.onPrimary,
  }[tone]
  return (
    <Text
      maxFontSizeMultiplier={2}
      {...props}
      style={StyleSheet.flatten([variants[variant], { color }, style])}
    />
  )
}
