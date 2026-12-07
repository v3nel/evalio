import { Fragment } from 'react'
import { StyleSheet, View } from 'react-native'
import { useRouter } from 'expo-router'
import type { ModuleSummary } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { Screen, TabHeader } from '@/components/layout'
import { ModuleRow } from '@/components/rows'
import { EmptyState, ErrorState, ScreenSkeleton } from '@/components/states'
import { SectionHeader, Separator } from '@/components/ui'
import { useModules } from '@/hooks/queries'
import { useSemester } from '@/hooks/useSemester'
import { space } from '@/theme/tokens'

function ModuleList({ title, modules }: { title: string; modules: ModuleSummary[] }) {
  const router = useRouter()
  if (modules.length === 0) return null
  return (
    <View>
      <SectionHeader
        title={title}
        right={
          <AppText variant="small" tone="muted" importantForAccessibility="no">
            Moyenne
          </AppText>
        }
      />
      {modules.map((module, index) => (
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
      ))}
    </View>
  )
}

/** Onglet « Notes » : ressources et SAÉs du semestre. Écran absent de Figma, déduit du design system. */
export default function NotesScreen() {
  const { semesterId } = useSemester()
  const modules = useModules(semesterId)
  const header = <TabHeader title="Mes notes" />

  if (modules.isPending) {
    return (
      <Screen header={header}>
        <ScreenSkeleton label="Chargement des notes…" />
      </Screen>
    )
  }
  if (modules.isError) {
    return (
      <Screen header={header}>
        <ErrorState error={modules.error} onRetry={() => void modules.refetch()} />
      </Screen>
    )
  }

  const resources = modules.data.filter((module) => module.kind === 'RESSOURCE')
  const saes = modules.data.filter((module) => module.kind === 'SAE')
  return (
    <Screen
      header={header}
      refreshing={modules.isRefetching}
      onRefresh={() => void modules.refetch()}
      testID="ecran-notes"
    >
      <AppText variant="body" tone="muted" style={styles.intro}>
        Vos moyennes par ressource et SAÉ. Touchez une ligne pour voir le détail des évaluations.
      </AppText>
      {modules.data.length === 0 ? (
        <EmptyState
          title="Aucune note pour ce semestre"
          body="Vos ressources et SAÉs s’afficheront dès la publication des premières notes."
        />
      ) : (
        <>
          <ModuleList title="Ressources" modules={resources} />
          <ModuleList title="SAÉs" modules={saes} />
        </>
      )}
    </Screen>
  )
}

const styles = StyleSheet.create({
  intro: { marginTop: -space.sm },
})
