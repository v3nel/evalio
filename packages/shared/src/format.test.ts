import { describe, expect, it } from 'vitest'
import {
  capitalize,
  formatDayMonth,
  formatDayMonthYear,
  formatGrade,
  formatGradeShort,
  formatPoints,
  formatUpdatedAt,
  plural,
} from './format'

describe('format', () => {
  it('note avec virgule et deux décimales', () => {
    expect(formatGrade(12.37)).toBe('12,37')
    expect(formatGrade(10)).toBe('10,00')
    expect(formatGrade(null)).toBe('—')
    expect(formatGradeShort(6)).toBe('6')
    expect(formatGradeShort(1.5)).toBe('1,5')
  })

  it('points au singulier sous 2', () => {
    expect(formatPoints(0.58)).toBe('0,58 point')
    expect(formatPoints(2.4)).toBe('2,40 points')
  })

  it('dates seules sans décalage de fuseau', () => {
    expect(formatDayMonth('2026-11-20')).toBe('20 nov.')
    expect(formatDayMonthYear('2026-12-15')).toBe('15 déc. 2026')
    expect(formatDayMonthYear(null)).toBe('—')
    expect(formatDayMonthYear('pas une date')).toBe('—')
  })

  it('heure de synchronisation à Paris', () => {
    expect(formatUpdatedAt('2026-11-20T13:32:00Z')).toBe('Mis à jour le 20 nov. à 14:32')
    expect(formatUpdatedAt(null)).toBe('Pas encore synchronisé avec ScoDoc')
  })

  it('petits utilitaires', () => {
    expect(capitalize('novembre')).toBe('Novembre')
    expect(plural(1, 'évaluation')).toBe('1 évaluation')
    expect(plural(4, 'évaluation')).toBe('4 évaluations')
  })
})
