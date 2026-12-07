import { describe, expect, it } from 'vitest'
import { MOCK_SEMESTERS, MOCK_STUDENT } from './mock'
import {
  defaultSemesterId,
  semesterLongLabel,
  semesterShortLabel,
  semesterTiming,
  todayIso,
} from './semester'

const [s1, s2] = MOCK_SEMESTERS

describe('semestres', () => {
  it('todayIso formate la date locale', () => {
    expect(todayIso(new Date(2026, 10, 5))).toBe('2026-11-05')
  })

  it('situation : en cours, à venir, terminé', () => {
    expect(semesterTiming(s1, '2026-11-20')).toBe('Semestre en cours')
    expect(semesterTiming(s2, '2026-11-20')).toBe('À venir · Pas encore de notes')
    expect(semesterTiming({ ...s2, isCurrent: false }, '2027-08-01')).toBe('Terminé')
  })

  it('semestre par défaut : profil, puis en cours, puis le plus récent', () => {
    expect(defaultSemesterId(MOCK_STUDENT, MOCK_SEMESTERS)).toBe('s1-2026')
    const orphan = { ...MOCK_STUDENT, currentSemesterId: 'inconnu' }
    expect(defaultSemesterId(orphan, MOCK_SEMESTERS)).toBe('s1-2026')
    expect(defaultSemesterId(orphan, [{ ...s1, isCurrent: false }, s2])).toBe('s2-2026')
  })

  it('libellés court et long', () => {
    expect(semesterShortLabel(s1)).toBe('S1 · 2026-2027')
    expect(semesterLongLabel(s1)).toBe('Semestre 1 · 2026-2027')
  })
})
