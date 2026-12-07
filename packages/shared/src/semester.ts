import type { Semester, StudentProfile } from './types'

/** Date du jour au format ISO `yyyy-MM-dd` (fuseau de l'appareil). */
export function todayIso(now: Date = new Date()): string {
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

/** Situation d'un semestre, affichée dans le choix du semestre (web et mobile). */
export function semesterTiming(semester: Semester, today: string = todayIso()): string {
  if (semester.isCurrent) return 'Semestre en cours'
  if (semester.startDate > today) return 'À venir · Pas encore de notes'
  return 'Terminé'
}

/** Semestre affiché par défaut : celui du profil, sinon le semestre en cours, sinon le plus récent. */
export function defaultSemesterId(student: StudentProfile, semesters: Semester[]): string {
  if (semesters.some((item) => item.id === student.currentSemesterId)) {
    return student.currentSemesterId
  }
  return (
    semesters.find((item) => item.isCurrent)?.id ??
    semesters.at(-1)?.id ??
    student.currentSemesterId ??
    ''
  )
}

/** `S1 · 2026-2027` (puce de l'en-tête mobile). */
export function semesterShortLabel(semester: Pick<Semester, 'code' | 'academicYear'>): string {
  return `${semester.code} · ${semester.academicYear}`
}

/** `Semestre 1 · 2026-2027`. */
export function semesterLongLabel(semester: Pick<Semester, 'label' | 'academicYear'>): string {
  return `${semester.label} · ${semester.academicYear}`
}
