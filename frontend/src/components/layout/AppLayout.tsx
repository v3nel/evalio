import { Suspense, useMemo, useState } from 'react'
import { Outlet } from 'react-router'
import * as Dialog from '@radix-ui/react-dialog'
import { X } from 'lucide-react'
import type { StudentProfile } from '@evalio/shared'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { ContentSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { Sidebar } from '@/components/layout/Sidebar.tsx'
import { TopBar } from '@/components/layout/TopBar.tsx'
import { useDashboard } from '@/hooks/useDashboard.ts'
import { useMe } from '@/hooks/useMe.ts'
import { defaultSemesterId, SemesterContext, useSemestersQuery } from '@/hooks/useSemester.ts'

const SEMESTER_STORAGE_KEY = 'evalio.semester'

function storedSemester(): string | null {
  try {
    return window.sessionStorage.getItem(SEMESTER_STORAGE_KEY)
  } catch {
    return null
  }
}

export function AppLayout() {
  const me = useMe()
  // RequireAuth garantit le profil avant de rendre ce layout.
  const student = me.data as StudentProfile
  const semestersQuery = useSemestersQuery()
  const [selected, setSelected] = useState<string | null>(storedSemester)
  const [menuOpen, setMenuOpen] = useState(false)

  const semesters = useMemo(() => semestersQuery.data ?? [], [semestersQuery.data])
  const semesterId =
    selected && semesters.some((item) => item.id === selected)
      ? selected
      : defaultSemesterId(student, semesters)

  const value = useMemo(
    () => ({
      student,
      semesters,
      semester: semesters.find((item) => item.id === semesterId),
      semesterId: semestersQuery.isSuccess ? semesterId : '',
      setSemesterId: (id: string) => {
        setSelected(id)
        try {
          window.sessionStorage.setItem(SEMESTER_STORAGE_KEY, id)
        } catch {
          // Stockage indisponible : le choix ne survit pas au rechargement.
        }
      },
    }),
    [student, semesters, semesterId, semestersQuery.isSuccess],
  )

  // Le badge de la cloche compte les notes « Nouveau » du tableau de bord (même requête, mise en cache).
  const dashboard = useDashboard(value.semesterId)
  const unreadCount = dashboard.data?.recentGrades.filter((grade) => grade.isNew).length ?? 0

  let content = (
    <Suspense fallback={<ContentSkeleton />}>
      <Outlet />
    </Suspense>
  )
  if (semestersQuery.isPending) content = <ContentSkeleton label="Chargement des semestres…" />
  else if (semestersQuery.isError) {
    content = (
      <ErrorState
        error={semestersQuery.error}
        onRetry={() => void semestersQuery.refetch()}
        showHomeLink={false}
      />
    )
  }

  return (
    <SemesterContext.Provider value={value}>
      <a
        href="#contenu"
        className="sr-only z-50 rounded-lg bg-brand px-4 py-2 text-sm font-semibold text-white focus:not-sr-only focus:fixed focus:top-2 focus:left-2"
      >
        Aller au contenu
      </a>
      <div className="flex min-h-svh bg-surface">
        <aside className="sticky top-0 hidden h-dvh shrink-0 lg:block" aria-label="Menu">
          <Sidebar student={student} />
        </aside>

        <Dialog.Root open={menuOpen} onOpenChange={setMenuOpen}>
          <Dialog.Portal>
            <Dialog.Overlay className="fixed inset-0 z-40 bg-ink/40 lg:hidden" />
            <Dialog.Content
              aria-describedby={undefined}
              className="fixed inset-y-0 left-0 z-50 flex max-w-[85vw] shadow-xl focus-visible:outline-none lg:hidden"
            >
              <Dialog.Title className="sr-only">Menu de navigation</Dialog.Title>
              <Sidebar student={student} onNavigate={() => setMenuOpen(false)} />
              <Dialog.Close
                className="absolute top-5 right-3 flex size-9 items-center justify-center rounded-lg text-muted hover:bg-surface hover:text-ink"
                aria-label="Fermer le menu"
              >
                <X className="size-5" aria-hidden="true" />
              </Dialog.Close>
            </Dialog.Content>
          </Dialog.Portal>
        </Dialog.Root>

        <div className="flex min-w-0 flex-1 flex-col">
          <TopBar
            semesters={semesters}
            semesterId={value.semesterId}
            onSemesterChange={value.setSemesterId}
            unreadCount={unreadCount}
            onMenuClick={() => setMenuOpen(true)}
          />
          <main id="contenu" tabIndex={-1} className="flex-1 focus-visible:outline-none">
            <div className="mx-auto w-full max-w-[1260px]">{content}</div>
          </main>
        </div>
      </div>
    </SemesterContext.Provider>
  )
}
