import { createContext, useContext } from 'react'
import { useQuery } from '@tanstack/react-query'
import { queryKeys, useApi, type Semester, type StudentProfile } from '@/api/index.ts'

export interface SemesterContextValue {
  student: StudentProfile
  semesters: Semester[]
  semester: Semester | undefined
  semesterId: string
  setSemesterId: (id: string) => void
}

export const SemesterContext = createContext<SemesterContextValue | undefined>(undefined)

export function useSemestersQuery() {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.semesters,
    queryFn: () => api.getSemesters(),
    staleTime: 5 * 60_000,
  })
}

export function useSemester(): SemesterContextValue {
  const context = useContext(SemesterContext)
  if (!context) {
    throw new Error('useSemester must be used within AppLayout')
  }
  return context
}

export { defaultSemesterId } from '@evalio/shared'
