import type { ReactNode } from 'react'
import {
  ActivityIndicator,
  Pressable,
  type PressableProps,
  StyleSheet,
  View,
  type ViewProps,
} from 'react-native'
import { AppText } from '@/components/AppText'
import { Icon, type IconName } from '@/components/Icon'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

interface ButtonProps extends Omit<PressableProps, 'children' | 'style'> {
  label: string
  variant?: 'primary' | 'secondary' | 'danger'
  icon?: IconName
  loading?: boolean
}

/** Bouton plein (bleu marine, « Se connecter avec l'ENT », « Fermer », « Terminé ») ou secondaire. */
export function Button({
  label,
  variant = 'primary',
  icon,
  loading,
  disabled,
  ...props
}: ButtonProps) {
  const { colors } = useTheme()
  const primary = variant === 'primary'
  const fg = primary ? colors.onPrimary : variant === 'danger' ? colors.danger : colors.text
  const isDisabled = disabled || loading
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: Boolean(isDisabled), busy: Boolean(loading) }}
      disabled={isDisabled}
      {...props}
      style={({ pressed }) => [
        styles.button,
        primary
          ? { backgroundColor: colors.primary }
          : { backgroundColor: colors.bg, borderColor: colors.border, borderWidth: 1 },
        (pressed || isDisabled) && { opacity: pressed ? 0.85 : 0.6 },
      ]}
    >
      {loading ? <ActivityIndicator color={fg} /> : null}
      <AppText variant="button" style={{ color: fg }}>
        {label}
      </AppText>
      {icon && !loading ? <Icon name={icon} size={20} color={fg} /> : null}
    </Pressable>
  )
}

/** Carte grise des maquettes (résumé, moyenne d'UE). */
export function Card({ style, children, ...props }: ViewProps & { children: ReactNode }) {
  const { colors } = useTheme()
  return (
    <View
      {...props}
      style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }, style]}
    >
      {children}
    </View>
  )
}

export function Separator() {
  const { colors } = useTheme()
  return <View style={[styles.separator, { backgroundColor: colors.border }]} />
}

/** Titre de section (« Mes UE », « Dernières notes ») avec action ou mention à droite. */
export function SectionHeader({ title, right }: { title: string; right?: ReactNode }) {
  return (
    <View style={styles.sectionHeader}>
      <AppText variant="section" accessibilityRole="header" style={styles.flex}>
        {title}
      </AppText>
      {right}
    </View>
  )
}

/** Lien texte bleu, zone tactile ≥ 44 pt. */
export function TextLink({
  label,
  onPress,
  accessibilityLabel,
}: {
  label: string
  onPress: () => void
  accessibilityLabel?: string
}) {
  return (
    <Pressable
      accessibilityRole="link"
      accessibilityLabel={accessibilityLabel ?? label}
      onPress={onPress}
      hitSlop={8}
      style={({ pressed }) => [styles.link, pressed && { opacity: 0.6 }]}
    >
      <AppText variant="label" tone="primary">
        {label}
      </AppText>
    </Pressable>
  )
}

export const styles = StyleSheet.create({
  flex: { flex: 1 },
  button: {
    minHeight: 52,
    borderRadius: radius.lg,
    paddingHorizontal: space.xl,
    paddingVertical: space.md,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: space.sm,
  },
  card: {
    borderWidth: 1,
    borderRadius: radius.lg,
    padding: space.lg,
  },
  separator: { height: StyleSheet.hairlineWidth },
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: space.md,
    minHeight: HIT_TARGET,
  },
  link: { minHeight: HIT_TARGET, justifyContent: 'center' },
})
