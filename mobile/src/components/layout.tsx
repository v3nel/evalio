import type { ReactNode } from 'react'
import { Pressable, RefreshControl, ScrollView, StyleSheet, View } from 'react-native'
import { useRouter } from 'expo-router'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { semesterShortLabel } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { Icon } from '@/components/Icon'
import { useSemester } from '@/hooks/useSemester'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

/** Écran défilant sous la barre d'état, avec « tirer pour actualiser ». */
export function Screen({
  header,
  children,
  refreshing = false,
  onRefresh,
  testID,
}: {
  header?: ReactNode
  children: ReactNode
  refreshing?: boolean
  onRefresh?: () => void
  testID?: string
}) {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <View
      style={[styles.root, { backgroundColor: colors.bg, paddingTop: insets.top }]}
      testID={testID}
    >
      {header}
      <ScrollView
        contentContainerStyle={styles.content}
        refreshControl={
          onRefresh ? (
            <RefreshControl
              refreshing={refreshing}
              onRefresh={onRefresh}
              tintColor={colors.primary}
              colors={[colors.primary]}
              accessibilityLabel="Actualiser"
            />
          ) : undefined
        }
      >
        {children}
      </ScrollView>
    </View>
  )
}

/** Puce « S1 · 2026-2027 ⌄ » qui ouvre la feuille « Choisir un semestre ». */
export function SemesterChip() {
  const { colors } = useTheme()
  const { semester, openSemesterSheet } = useSemester()
  const label = semester ? semesterShortLabel(semester) : 'Semestre'
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`Semestre affiché : ${semester ? `${semester.label} ${semester.academicYear}` : 'aucun'}. Changer de semestre`}
      onPress={openSemesterSheet}
      style={({ pressed }) => [
        styles.chip,
        { backgroundColor: colors.surface, borderColor: colors.border },
        pressed && { opacity: 0.7 },
      ]}
    >
      <AppText variant="label">{label}</AppText>
      <Icon name="chevronBas" size={18} color={colors.textMuted} />
    </Pressable>
  )
}

/** En-tête de l'accueil : logo, puce semestre, cloche (point bleu s'il y a des nouvelles notes). */
export function HomeHeader({ hasNew, onBell }: { hasNew: boolean; onBell: () => void }) {
  const { colors } = useTheme()
  return (
    <View style={styles.header}>
      <AppText variant="logo" tone="primary" accessibilityRole="header" style={styles.flex}>
        Evalio
      </AppText>
      <SemesterChip />
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={hasNew ? 'Notifications : nouvelles notes' : 'Notifications'}
        onPress={onBell}
        hitSlop={4}
        style={styles.iconButton}
      >
        <Icon name="cloche" color={colors.text} />
        {hasNew ? (
          <View
            testID="cloche-pastille"
            style={[styles.dot, { backgroundColor: colors.primary, borderColor: colors.bg }]}
          />
        ) : null}
      </Pressable>
    </View>
  )
}

/** En-tête des détails : retour, code (« UE1.3 », « R1.03 »), puce semestre. */
export function DetailHeader({ code }: { code: string }) {
  const { colors } = useTheme()
  const router = useRouter()
  return (
    <View style={styles.header}>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Retour"
        onPress={() => (router.canGoBack() ? router.back() : router.navigate('/'))}
        style={styles.iconButton}
      >
        <Icon name="chevronGauche" color={colors.text} />
      </Pressable>
      <AppText variant="bodyStrong" style={styles.flex} accessibilityRole="header">
        {code}
      </AppText>
      <SemesterChip />
    </View>
  )
}

/** En-tête des onglets déduits (Notes, UE, Profil). */
export function TabHeader({ title }: { title: string }) {
  return (
    <View style={styles.header}>
      <AppText variant="title" accessibilityRole="header" style={styles.flex}>
        {title}
      </AppText>
      <SemesterChip />
    </View>
  )
}

const styles = StyleSheet.create({
  root: { flex: 1 },
  flex: { flex: 1 },
  content: { paddingHorizontal: space.lg, paddingBottom: space.xxl, gap: space.xl },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.sm,
    paddingHorizontal: space.lg,
    paddingVertical: space.md,
  },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.sm,
    minHeight: HIT_TARGET,
    paddingHorizontal: space.md,
    borderRadius: radius.lg,
    borderWidth: 1,
  },
  iconButton: {
    width: HIT_TARGET,
    height: HIT_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
  },
  dot: {
    position: 'absolute',
    top: 8,
    right: 9,
    width: 9,
    height: 9,
    borderRadius: 5,
    borderWidth: 1.5,
  },
})
