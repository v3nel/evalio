import { Fragment } from 'react'
import { StyleSheet, View } from 'react-native'
import { useLocalSearchParams } from 'expo-router'
import { formatGrade, plural } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { BigGrade } from '@/components/grades'
import { DetailHeader, Screen } from '@/components/layout'
import { EvaluationRow } from '@/components/rows'
import { EmptyState, ErrorState, ScreenSkeleton } from '@/components/states'
import { Card, SectionHeader, Separator } from '@/components/ui'
import { useModule } from '@/hooks/queries'
import { space } from '@/theme/tokens'

/** Détail d'une ressource ou SAÉ (Figma mobile 04). */
export default function ResourceDetailScreen() {
  const { moduleId } = useLocalSearchParams<{ moduleId: string }>()
  const module = useModule(moduleId)

  if (module.isPending) {
    return (
      <Screen header={<DetailHeader code="Ressource" />}>
        <ScreenSkeleton label="Chargement de la ressource…" />
      </Screen>
    )
  }
  if (module.isError) {
    return (
      <Screen header={<DetailHeader code="Ressource" />}>
        <ErrorState error={module.error} onRetry={() => void module.refetch()} />
      </Screen>
    )
  }

  const data = module.data
  return (
    <Screen
      header={<DetailHeader code={data.code} />}
      refreshing={module.isRefetching}
      onRefresh={() => void module.refetch()}
      testID="ecran-detail-ressource"
    >
      <AppText variant="heading" accessibilityRole="header">
        {data.title}
      </AppText>

      <Card style={styles.card}>
        <View style={styles.flex}>
          <AppText variant="caption" tone="muted">
            Moyenne de la {data.kind === 'SAE' ? 'SAÉ' : 'ressource'}
          </AppText>
          <BigGrade score={data.average} size={36} variant="heading" />
        </View>
        {data.promotionAverage != null ? (
          <View
            style={styles.promotion}
            accessible
            accessibilityLabel={`Moyenne de la promotion : ${formatGrade(data.promotionAverage)} sur 20, ${plural(data.promotionCount, 'étudiant')}`}
          >
            <AppText variant="caption" tone="muted">
              Promotion
            </AppText>
            <AppText variant="bodyStrong" tone="muted">
              {formatGrade(data.promotionAverage)} /20
            </AppText>
            <AppText variant="small" tone="muted">
              {plural(data.promotionCount, 'étudiant')}
            </AppText>
          </View>
        ) : null}
      </Card>

      <View>
        <SectionHeader
          title="Évaluations"
          right={
            <AppText variant="small" tone="muted">
              {data.countedEvaluations} sur {data.totalEvaluations} prises en compte
            </AppText>
          }
        />
        {data.evaluations.length === 0 ? (
          <EmptyState
            title="Aucune évaluation"
            body="Les évaluations apparaîtront ici dès leur publication."
          />
        ) : (
          data.evaluations.map((evaluation, index) => (
            <Fragment key={evaluation.id}>
              {index > 0 ? <Separator /> : null}
              <EvaluationRow evaluation={evaluation} />
            </Fragment>
          ))
        )}
      </View>

      <AppText variant="small" tone="muted">
        Une absence non justifiée compte 0/20 ; les absences justifiées et les notes en attente ne
        comptent pas. En cas d’erreur, contactez votre enseignant.
      </AppText>
    </Screen>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1, gap: space.xs },
  card: { flexDirection: 'row', alignItems: 'flex-end', gap: space.md },
  promotion: { alignItems: 'flex-end', gap: 2 },
})
