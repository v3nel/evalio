import type { ReactNode } from 'react'
import { Pressable, StyleSheet, Switch, View } from 'react-native'
import { useMutation } from '@tanstack/react-query'
import { useRouter } from 'expo-router'
import { isApiError, isNotFound } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { Icon } from '@/components/Icon'
import { Screen, TabHeader } from '@/components/layout'
import { ErrorState, ScreenSkeleton } from '@/components/states'
import { Button, Card } from '@/components/ui'
import { requestNotificationPermission } from '@/features/newGrades'
import { useSettings, useUpdateSettings } from '@/hooks/queries'
import { useLogout } from '@/hooks/useLogout'
import { useSemester } from '@/hooks/useSemester'
import { shareExport } from '@/services/exportFile'
import { useApi } from '@/services/services'
import { type ThemePreference, useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

const THEMES: { value: ThemePreference; label: string }[] = [
  { value: 'light', label: 'Clair' },
  { value: 'dark', label: 'Sombre' },
  { value: 'system', label: 'Système' },
]

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card style={styles.section}>
      <AppText variant="bodyStrong" accessibilityRole="header">
        {title}
      </AppText>
      {children}
    </Card>
  )
}

function exportErrorMessage(error: unknown): string {
  if (isNotFound(error)) return 'L’export n’est pas encore disponible.'
  if (isApiError(error) && error.code === 'RATE_LIMITED') {
    return 'Trop d’exports récents : réessayez dans une heure.'
  }
  return 'L’export a échoué. Réessayez.'
}

/** Onglet « Profil » : identité ENT, thème, notifications, export, confidentialité, déconnexion. Déduit. */
export default function ProfilScreen() {
  const api = useApi()
  const router = useRouter()
  const { colors, preference, setPreference } = useTheme()
  const { student } = useSemester()
  const settings = useSettings()
  const update = useUpdateSettings()
  const logout = useLogout()
  const exportData = useMutation({
    mutationFn: async () => shareExport(await api.exportData()),
  })
  const header = <TabHeader title="Profil" />

  if (settings.isPending) {
    return (
      <Screen header={header}>
        <ScreenSkeleton label="Chargement du profil…" />
      </Screen>
    )
  }
  if (settings.isError) {
    return (
      <Screen header={header}>
        <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
      </Screen>
    )
  }

  function chooseTheme(value: ThemePreference) {
    setPreference(value)
    update.mutate({ theme: value })
  }

  async function toggleNotifications(value: boolean) {
    if (value) {
      const granted = await requestNotificationPermission()
      if (!granted) {
        update.reset()
        return
      }
    }
    update.mutate({ notifyOnNewGrade: value })
  }

  const notify = update.isPending
    ? (update.variables?.notifyOnNewGrade ?? settings.data.notifyOnNewGrade)
    : settings.data.notifyOnNewGrade

  return (
    <Screen header={header} testID="ecran-profil">
      <Section title="Mon compte">
        {[
          ['Nom', `${student.firstName} ${student.lastName}`],
          ['Courriel', student.email],
          ['Formation', `${student.group} · ${student.formation}`],
          ['Établissement', student.campus],
        ].map(([term, value]) => (
          <View key={term} accessible accessibilityLabel={`${term} : ${value}`}>
            <AppText variant="small" tone="muted">
              {term}
            </AppText>
            <AppText variant="bodyStrong">{value}</AppText>
          </View>
        ))}
        <AppText variant="small" tone="muted">
          Ces informations proviennent de l’ENT et de ScoDoc.
        </AppText>
      </Section>

      <Section title="Affichage">
        <View accessibilityRole="radiogroup" style={styles.segmented}>
          {THEMES.map((item) => {
            const active = preference === item.value
            return (
              <Pressable
                key={item.value}
                accessibilityRole="radio"
                accessibilityState={{ checked: active }}
                accessibilityLabel={`Thème ${item.label.toLowerCase()}`}
                onPress={() => chooseTheme(item.value)}
                style={[
                  styles.segment,
                  {
                    backgroundColor: active ? colors.primarySoft : colors.bg,
                    borderColor: colors.border,
                  },
                ]}
              >
                <AppText
                  variant="label"
                  style={{ color: active ? colors.primary : colors.textMuted }}
                >
                  {item.label}
                </AppText>
              </Pressable>
            )
          })}
        </View>
        <AppText variant="small" tone="muted">
          « Système » suit le réglage clair ou sombre de votre téléphone.
        </AppText>
      </Section>

      <Section title="Notifications">
        <View style={styles.switchRow}>
          <AppText variant="body" style={styles.flex} nativeID="libelle-notifications">
            Me signaler les nouvelles notes
          </AppText>
          <Switch
            value={notify}
            onValueChange={(value) => void toggleNotifications(value)}
            disabled={update.isPending}
            accessibilityLabel="Me signaler les nouvelles notes"
            trackColor={{ true: colors.primary, false: colors.border }}
            thumbColor={colors.bg}
          />
        </View>
        <AppText variant="small" tone="muted">
          Les nouvelles notes s’affichent à l’ouverture de l’app. Les notifications du téléphone
          demandent votre autorisation.
        </AppText>
        {update.isError ? (
          <AppText variant="small" tone="danger" accessibilityRole="alert">
            L’enregistrement a échoué. Réessayez.
          </AppText>
        ) : null}
      </Section>

      <Section title="Mes données">
        <AppText variant="caption" tone="muted">
          Téléchargez toutes les données qu’Evalio détient sur vous (fichier JSON).
        </AppText>
        <Button
          label="Exporter mes données"
          variant="secondary"
          loading={exportData.isPending}
          onPress={() => exportData.mutate()}
        />
        {exportData.isError ? (
          <AppText variant="small" tone="danger" accessibilityRole="alert">
            {exportErrorMessage(exportData.error)}
          </AppText>
        ) : null}
        <Pressable
          accessibilityRole="link"
          accessibilityLabel="Confidentialité et protection des données"
          onPress={() => router.push('/confidentialite')}
          style={styles.linkRow}
        >
          <AppText variant="label" tone="primary" style={styles.flex}>
            Confidentialité
          </AppText>
          <Icon name="chevronDroite" size={20} color={colors.primary} />
        </Pressable>
      </Section>

      <Button
        label={logout.isPending ? 'Déconnexion…' : 'Se déconnecter'}
        variant="danger"
        loading={logout.isPending}
        onPress={() => logout.mutate()}
      />
    </Screen>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  section: { gap: space.md },
  segmented: { flexDirection: 'row', gap: space.sm, flexWrap: 'wrap' },
  segment: {
    minHeight: HIT_TARGET,
    paddingHorizontal: space.lg,
    justifyContent: 'center',
    borderRadius: radius.md,
    borderWidth: 1,
  },
  switchRow: { flexDirection: 'row', alignItems: 'center', gap: space.md, minHeight: HIT_TARGET },
  linkRow: { flexDirection: 'row', alignItems: 'center', minHeight: HIT_TARGET },
})
