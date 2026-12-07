import { useCallback, useEffect, useMemo, useState } from 'react'
import { StyleSheet, View } from 'react-native'
import { Redirect, Tabs, usePathname, useRouter } from 'expo-router'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { isStudentNotFound, isUnauthorized } from '@evalio/shared'
import { Icon, type IconName } from '@/components/Icon'
import { NewGradeSheet, SemesterSheet } from '@/components/sheets'
import { ErrorState, ScreenSkeleton } from '@/components/states'
import { StudentNotLinked } from '@/components/StudentNotLinked'
import { useNewGrades } from '@/features/newGrades'
import { NewGradesContext, type NewGradesContextValue } from '@/features/newGradesContext'
import { useDashboard, useMe, useSemesters, useSettings } from '@/hooks/queries'
import { SemesterProvider, useSemester } from '@/hooks/useSemester'
import { useTheme } from '@/theme/ThemeProvider'
import { fonts } from '@/theme/tokens'

const TABS: { name: string; title: string; icon: IconName }[] = [
  { name: 'index', title: 'Accueil', icon: 'accueil' },
  { name: 'notes', title: 'Notes', icon: 'notes' },
  { name: 'ue', title: 'UE', icon: 'ue' },
  { name: 'profil', title: 'Profil', icon: 'profil' },
]

function AppTabs() {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <Tabs
      backBehavior="history"
      screenOptions={{
        headerShown: false,
        tabBarActiveTintColor: colors.primary,
        tabBarInactiveTintColor: colors.tabInactive,
        tabBarStyle: {
          backgroundColor: colors.bg,
          borderTopColor: colors.border,
          minHeight: 64 + insets.bottom,
          paddingTop: 6,
        },
        tabBarLabelStyle: { fontFamily: fonts.medium, fontSize: 12 },
        tabBarAllowFontScaling: true,
        sceneStyle: { backgroundColor: colors.bg },
      }}
    >
      {TABS.map((tab) => (
        <Tabs.Screen
          key={tab.name}
          name={tab.name}
          options={{
            title: tab.title,
            tabBarAccessibilityLabel: `${tab.title}, onglet`,
            tabBarButtonTestID: `onglet-${tab.name}`,
            tabBarIcon: ({ color }) => <Icon name={tab.icon} color={String(color)} />,
          }}
        />
      ))}
    </Tabs>
  )
}

/** Feuilles globales : semestre (puce d'en-tête) et nouvelles notes (ouverture de l'app, cloche). */
function SignedInShell({
  semesterSheetOpen,
  closeSemesterSheet,
}: {
  semesterSheetOpen: boolean
  closeSemesterSheet: () => void
}) {
  const { student, semesters, semesterId, setSemesterId } = useSemester()
  const router = useRouter()
  const pathname = usePathname()
  const settings = useSettings()
  const { setPreference } = useTheme()
  const serverTheme = settings.data?.theme
  // Le thème choisi sur un autre appareil (ou sur le web) suit le compte.
  useEffect(() => {
    if (serverTheme) setPreference(serverTheme)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [serverTheme])
  const displayed = useDashboard(semesterId)
  const current = useDashboard(student.currentSemesterId)
  const dashboards = useMemo(() => [displayed.data, current.data], [displayed.data, current.data])
  const { all, unseen, ready, markSeen } = useNewGrades({
    dashboards,
    displayedSemesterId: semesterId,
    notify: settings.data?.notifyOnNewGrade ?? false,
  })
  const [bellOpen, setBellOpen] = useState(false)
  const [dismissed, setDismissed] = useState(false)

  const autoOpen = ready && !dismissed && unseen.length > 0
  const sheetItems = bellOpen ? all : unseen

  function closeNewGrades() {
    markSeen(sheetItems.map((item) => item.grade.evaluationId))
    setDismissed(true)
    setBellOpen(false)
  }

  function selectSemester(id: string) {
    setSemesterId(id)
    // Depuis un détail, changer de semestre ramène à l'accueil de ce semestre.
    if (id !== semesterId && pathname !== '/' && pathname.split('/').length > 2) {
      closeSemesterSheet()
      router.navigate('/')
    }
  }

  const context = useMemo<NewGradesContextValue>(
    () => ({ hasUnseen: unseen.length > 0, openNewGrades: () => setBellOpen(true) }),
    [unseen.length],
  )

  return (
    <NewGradesContext.Provider value={context}>
      <View style={styles.root}>
        <AppTabs />
      </View>
      <SemesterSheet
        visible={semesterSheetOpen}
        semesters={semesters}
        selectedId={semesterId}
        onSelect={selectSemester}
        onClose={closeSemesterSheet}
      />
      <NewGradeSheet
        visible={!semesterSheetOpen && (bellOpen || autoOpen)}
        items={sheetItems}
        onClose={closeNewGrades}
      />
    </NewGradesContext.Provider>
  )
}

/**
 * Garde des onglets : session (401 → connexion), compte rattaché (`STUDENT_NOT_FOUND`), semestres.
 */
export default function TabsLayout() {
  const me = useMe()
  const semesters = useSemesters(me.isSuccess)
  const [semesterSheetOpen, setSemesterSheetOpen] = useState(false)
  const openSheet = useCallback(() => setSemesterSheetOpen(true), [])
  const closeSheet = useCallback(() => setSemesterSheetOpen(false), [])
  const insets = useSafeAreaInsets()
  const { colors } = useTheme()

  if (me.isError) {
    if (isUnauthorized(me.error)) return <Redirect href="/connexion" />
    if (isStudentNotFound(me.error)) return <StudentNotLinked />
  }
  const error = me.error ?? semesters.error
  if (error) {
    return (
      <View style={[styles.root, { paddingTop: insets.top, backgroundColor: colors.bg }]}>
        <ErrorState
          error={error}
          onRetry={() => void (me.isError ? me.refetch() : semesters.refetch())}
        />
      </View>
    )
  }
  if (!me.data || !semesters.data) {
    return (
      <View style={[styles.root, { paddingTop: insets.top, backgroundColor: colors.bg }]}>
        <ScreenSkeleton label="Chargement de votre semestre…" />
      </View>
    )
  }

  return (
    <SemesterProvider student={me.data} semesters={semesters.data} onOpenSheet={openSheet}>
      <SignedInShell semesterSheetOpen={semesterSheetOpen} closeSemesterSheet={closeSheet} />
    </SemesterProvider>
  )
}

const styles = StyleSheet.create({
  root: { flex: 1 },
})
