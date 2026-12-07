import { Fragment } from 'react'
import { StyleSheet, View } from 'react-native'
import { useLocalSearchParams, useRouter } from 'expo-router'
import { formatPoints, pointsToThreshold, VALIDATION_THRESHOLD } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { BigGrade, StatusChip } from '@/components/grades'
import { DetailHeader, Screen } from '@/components/layout'
import { ModuleRow } from '@/components/rows'
import { SimulationCard } from '@/components/SimulationCard'
import { EmptyState, ErrorState, ScreenSkeleton } from '@/components/states'
import { Card, SectionHeader, Separator } from '@/components/ui'
import { useUe } from '@/hooks/queries'
import { space } from '@/theme/tokens'

function thresholdLine(average: number | null): string {
  if (average == null) return `Seuil : ${VALIDATION_THRESHOLD}/20 · pas encore de moyenne`
  const missing = pointsToThreshold(average)
  return missing > 0
    ? `Seuil : ${VALIDATION_THRESHOLD}/20 · ${formatPoints(missing)} à gagner`
    : `Seuil : ${VALIDATION_THRESHOLD}/20 · atteint`
}

/** Détail d'une UE (Figma mobile 03). */
export default function UeDetailScreen() {
  const { ueId } = useLocalSearchParams<{ ueId: string }>()
  const router = useRouter()
  const ue = useUe(ueId)

  if (ue.isPending) {
    return (
      <Screen header={<DetailHeader code="UE" />}>
        <ScreenSkeleton label="Chargement de l’UE…" />
      </Screen>
    )
  }
  if (ue.isError) {
    return (
      <Screen header={<DetailHeader code="UE" />}>
        <ErrorState error={ue.error} onRetry={() => void ue.refetch()} />
      </Screen>
    )
  }

  const data = ue.data
  return (
    <Screen
      header={<DetailHeader code={data.code} />}
      refreshing={ue.isRefetching}
      onRefresh={() => void ue.refetch()}
      testID="ecran-detail-ue"
    >
      <AppText variant="heading" accessibilityRole="header">
        {data.title}
      </AppText>

      <Card style={styles.average}>
        <View style={styles.averageRow}>
          <View style={styles.flex}>
            <BigGrade score={data.average} size={36} variant="heading" />
          </View>
          <StatusChip kind={data.status} colored />
        </View>
        <AppText variant="small" tone="muted">
          {thresholdLine(data.average)}
        </AppText>
      </Card>

      <View>
        <SectionHeader
          title="Ressources et SAÉs"
          right={
            <AppText variant="small" tone="muted" importantForAccessibility="no">
              Coef. UE
            </AppText>
          }
        />
        {data.modules.length === 0 ? (
          <EmptyState
            title="Aucune ressource"
            body="Aucune ressource ni SAÉ n’est encore rattachée à cette UE."
          />
        ) : (
          data.modules.map((module, index) => (
            <Fragment key={module.id}>
              {index > 0 ? <Separator /> : null}
              <ModuleRow
                module={module}
                coefficient={module.coefficient}
                onPress={() =>
                  router.push({ pathname: '/notes/[moduleId]', params: { moduleId: module.id } })
                }
              />
            </Fragment>
          ))
        )}
      </View>

      <SimulationCard ue={data} />

      <AppText variant="small" tone="muted">
        Validation définitive après délibération du jury. Les simulations ne modifient pas vos
        notes.
      </AppText>
    </Screen>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  average: { gap: space.xs },
  averageRow: { flexDirection: 'row', alignItems: 'center', gap: space.md },
})
