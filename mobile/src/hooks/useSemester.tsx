import { createContext, type ReactNode, useContext, useMemo, useState } from 'react'
import { defaultSemesterId, type Semester, type StudentProfile } from '@evalio/shared'

export interface SemesterContextValue {
  student: StudentProfile
  semesters: Semester[]
  semester: Semester | undefined
  semesterId: string
  setSemesterId: (id: string) => void
  /** Ouvre la feuille « Choisir un semestre ». */
  openSemesterSheet: () => void
}

const SemesterContext = createContext<SemesterContextValue | undefined>(undefined)

export function SemesterProvider({
  student,
  semesters,
  onOpenSheet,
  children,
}: {
  student: StudentProfile
  semesters: Semester[]
  onOpenSheet: () => void
  children: ReactNode
}) {
  const [selected, setSelected] = useState<string | null>(null)
  const semesterId =
    selected && semesters.some((item) => item.id === selected)
      ? selected
      : defaultSemesterId(student, semesters)

  const value = useMemo<SemesterContextValue>(
    () => ({
      student,
      semesters,
      semesterId,
      semester: semesters.find((item) => item.id === semesterId),
      setSemesterId: setSelected,
      openSemesterSheet: onOpenSheet,
    }),
    [student, semesters, semesterId, onOpenSheet],
  )
  return <SemesterContext.Provider value={value}>{children}</SemesterContext.Provider>
}

export function useSemester(): SemesterContextValue {
  const context = useContext(SemesterContext)
  if (!context) throw new Error('useSemester doit être utilisé sous le layout des onglets')
  return context
}
