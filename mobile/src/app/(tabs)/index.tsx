import { Fragment } from 'react'
import { ScrollView, StyleSheet, View } from 'react-native'
import { useRouter } from 'expo-router'
import { formatUpdatedAt, VALIDATION_THRESHOLD } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { BigGrade } from '@/components/grades'
import { HomeHeader, Screen } from '@/components/layout'
import { RecentGradeRow, UeCard } from '@/components/rows'
import { EmptyState, ErrorState, ScreenSkeleton } from '@/components/states'
import { Card, SectionHeader, Separator, TextLink } from '@/components/ui'
import { useNewGradesSheet } from '@/features/newGradesContext'
import { useDashboard } from '@/hooks/queries'
import { useSemester } from '@/hooks/useSemester'
import { space } from '@/theme/tokens'

const RECENT_LIMIT = 5

/** Accueil (Figma mobile 02). */
export default function AccueilScreen() {
  const router = useRouter()
  const { student, semesterId } = useSemester()
  const dashboard = useDashboard(semesterId)
  const { hasUnseen, openNewGrades } = useNewGradesSheet()

  const header = <HomeHeader hasNew={hasUnseen} onBell={openNewGrades} />

  if (dashboard.isPending) {
    return (
      <Screen header={header}>
        <ScreenSkeleton label="Chargement de l’accueil…" />
      </Screen>
    )
  }
  if (dashboard.isError) {
    return (
      <Screen header={header}>
        <ErrorState error={dashboard.error} onRetry={() => void dashboard.refetch()} />
      </Screen>
    )
  }

  const data = dashboard.data
  const ues = data.ueAverages
  const validated = ues.filter(
    (ue) => ue.average != null && ue.average >= VALIDATION_THRESHOLD,
  ).length
  const recent = data.recentGrades.slice(0, RECENT_LIMIT)

  return (
    <Screen
      header={header}
      refreshing={dashboard.isRefetching}
      onRefresh={() => void dashboard.refetch()}
      testID="ecran-accueil"
    >
      <View style={styles.greeting}>
        <AppText variant="title" accessibilityRole="header">
          Bonjour {student.firstName}
        </AppText>
        <AppText variant="body" tone="muted">
          Votre semestre en un coup d’œil.
        </AppText>
      </View>

      <Card style={styles.summary}>
        <View style={styles.summaryRow}>
          <View style={styles.flex}>
            <AppText variant="label" tone="muted" style={styles.summaryLabel}>
              Moyenne du semestre
            </AppText>
            <BigGrade score={data.overallAverage} colored={false} />
          </View>
          {ues.length > 0 ? (
            <View
              style={styles.summaryRight}
              accessible
              accessibilityLabel={`${validated} UE sur ${ues.length} à 10 sur 20 ou plus`}
            >
              <AppText variant="section">
                {validated} sur {ues.length}
              </AppText>
              <AppText variant="small" tone="muted">
                UE ≥ 10/20
              </AppText>
            </View>
          ) : null}
        </View>
        <AppText variant="small" tone="muted">
          Moyenne indicative · Avant jury
        </AppText>
      </Card>

      <View style={styles.section}>
        <SectionHeader
          title="Mes UE"
          right={
            ues.length > 0 ? (
              <AppText variant="small" tone="muted" importantForAccessibility="no">
                {ues.length} UE · Faire défiler →
              </AppText>
            ) : null
          }
        />
        {ues.length === 0 ? (
          <EmptyState
            title="Aucune UE pour ce semestre"
            body="Les UE apparaîtront dès que ScoDoc publiera vos premières notes."
          />
        ) : (
          <>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={styles.carousel}
              style={styles.bleed}
              accessibilityLabel="Mes UE"
            >
              {ues.map((ue) => (
                <UeCard
                  key={ue.id}
                  ue={ue}
                  onPress={() => router.push({ pathname: '/ue/[ueId]', params: { ueId: ue.id } })}
                />
              ))}
            </ScrollView>
            <AppText variant="small" tone="muted">
              Seuil de validation : 10/20
            </AppText>
          </>
        )}
      </View>

      <View style={styles.section}>
        <SectionHeader
          title="Dernières notes"
          right={
            data.recentGrades.length > 0 ? (
              <TextLink
                label="Tout voir"
                accessibilityLabel="Tout voir : toutes mes notes"
                onPress={() => router.navigate('/notes')}
              />
            ) : null
          }
        />
        {recent.length === 0 ? (
          <EmptyState
            title="Aucune note publiée"
            body="Vos notes s’afficheront ici dès leur publication dans ScoDoc."
          />
        ) : (
          <View>
            {recent.map((grade, index) => (
              <Fragment key={grade.evaluationId}>
                {index > 0 ? <Separator /> : null}
                <RecentGradeRow
                  grade={grade}
                  onPress={() =>
                    router.push({
                      pathname: '/notes/[moduleId]',
                      params: { moduleId: grade.moduleId },
                    })
                  }
                />
              </Fragment>
            ))}
          </View>
        )}
        <AppText variant="small" tone="muted">
          {formatUpdatedAt(data.lastSyncAt)}
        </AppText>
      </View>
    </Screen>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  greeting: { gap: space.xs },
  summary: { gap: space.md },
  summaryRow: { flexDirection: 'row', alignItems: 'flex-end', gap: space.md },
  summaryLabel: { fontFamily: 'Inter_400Regular', marginBottom: space.sm },
  summaryRight: { alignItems: 'flex-end', paddingBottom: space.sm },
  section: { gap: space.md },
  bleed: { marginHorizontal: -space.lg },
  carousel: { gap: space.md, paddingHorizontal: space.lg },
})
