import { Fragment } from 'react'
import { Pressable, StyleSheet, View } from 'react-native'
import { useRouter } from 'expo-router'
import { formatGradeShort, STATUS_LABELS, type UeSummary } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { gradeA11yLabel, ScorePill, StatusChip } from '@/components/grades'
import { Icon } from '@/components/Icon'
import { Screen, TabHeader } from '@/components/layout'
import { EmptyState, ErrorState, ScreenSkeleton } from '@/components/states'
import { Separator } from '@/components/ui'
import { useUes } from '@/hooks/queries'
import { useSemester } from '@/hooks/useSemester'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, space } from '@/theme/tokens'

function UeRow({ ue, onPress }: { ue: UeSummary; onPress: () => void }) {
  const { colors } = useTheme()
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${ue.code}, ${ue.title}, ${formatGradeShort(ue.ects)} ECTS. Moyenne ${gradeA11yLabel(ue.average)}. ${STATUS_LABELS[ue.status]}`}
      onPress={onPress}
      style={({ pressed }) => [styles.row, pressed && { opacity: 0.7 }]}
    >
      <View style={styles.text}>
        <AppText variant="label">{ue.code}</AppText>
        <AppText variant="body">{ue.title}</AppText>
        <View style={styles.meta}>
          <StatusChip kind={ue.status} />
          <AppText variant="small" tone="muted">
            {formatGradeShort(ue.ects)} ECTS
          </AppText>
        </View>
      </View>
      <ScorePill score={ue.average} />
      <Icon name="chevronDroite" size={20} color={colors.textMuted} />
    </Pressable>
  )
}

/** Onglet « UE » : liste des UE du semestre. Écran absent de Figma, déduit du design system. */
export default function UeListScreen() {
  const router = useRouter()
  const { semesterId } = useSemester()
  const ues = useUes(semesterId)
  const header = <TabHeader title="Mes UE" />

  if (ues.isPending) {
    return (
      <Screen header={header}>
        <ScreenSkeleton label="Chargement des UE…" />
      </Screen>
    )
  }
  if (ues.isError) {
    return (
      <Screen header={header}>
        <ErrorState error={ues.error} onRetry={() => void ues.refetch()} />
      </Screen>
    )
  }

  return (
    <Screen
      header={header}
      refreshing={ues.isRefetching}
      onRefresh={() => void ues.refetch()}
      testID="ecran-ue"
    >
      <AppText variant="body" tone="muted" style={styles.intro}>
        Une UE est validée à partir de 10/20 de moyenne. Statuts indicatifs, sous réserve du jury.
      </AppText>
      {ues.data.length === 0 ? (
        <EmptyState
          title="Aucune UE pour ce semestre"
          body="Les UE apparaîtront dès que ScoDoc publiera vos premières notes."
        />
      ) : (
        <View>
          {ues.data.map((ue, index) => (
            <Fragment key={ue.id}>
              {index > 0 ? <Separator /> : null}
              <UeRow
                ue={ue}
                onPress={() => router.push({ pathname: '/ue/[ueId]', params: { ueId: ue.id } })}
              />
            </Fragment>
          ))}
        </View>
      )}
    </Screen>
  )
}

const styles = StyleSheet.create({
  intro: { marginTop: -space.sm },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.md,
    minHeight: HIT_TARGET,
    paddingVertical: space.lg,
  },
  text: { flex: 1, gap: 4 },
  meta: { flexDirection: 'row', alignItems: 'center', gap: space.sm, marginTop: 2 },
})
