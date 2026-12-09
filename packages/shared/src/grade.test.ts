import { describe, expect, it } from 'vitest'
import {
  displayedScore,
  evaluationStatusKind,
  gradeTone,
  pointsToThreshold,
  progressTowardThreshold,
  ueStatus,
  ueWeightedSum,
} from './grade'

describe('gradeTone', () => {
  it.each([
    [18, 'good'],
    [12, 'good'],
    [11.99, 'warn'],
    [10, 'warn'],
    [9.99, 'bad'],
    [0, 'bad'],
  ] as const)('%s → %s', (score, tone) => {
    expect(gradeTone(score)).toBe(tone)
  })

  it('reste neutre sans note ou pour ABJ / DISP / ATT', () => {
    expect(gradeTone(null)).toBe('neutral')
    expect(gradeTone(15, 'ABJ')).toBe('neutral')
    expect(gradeTone(15, 'DISP')).toBe('neutral')
    expect(gradeTone(null, 'ATT')).toBe('neutral')
  })

  it('colore une absence non justifiée (0/20)', () => {
    expect(gradeTone(0, 'ABS')).toBe('bad')
  })
})

describe('displayedScore', () => {
  it('affiche 0 pour une absence sans score', () => {
    expect(displayedScore({ status: 'ABS', score: null })).toBe(0)
  })
  it('masque les statuts non comptés', () => {
    expect(displayedScore({ status: 'ATT', score: null })).toBeNull()
    expect(displayedScore({ status: 'ABJ', score: 12 })).toBeNull()
  })
})

describe('UE', () => {
  it('statut selon la moyenne et la complétude', () => {
    expect(ueStatus(null, false)).toBe('en_cours')
    expect(ueStatus(9.42, true)).toBe('non_validee')
    expect(ueStatus(11.2, false)).toBe('en_cours')
    expect(ueStatus(13.5, true)).toBe('validee')
  })

  it('progression et points manquants', () => {
    expect(progressTowardThreshold(9.42)).toBeCloseTo(94.2)
    expect(progressTowardThreshold(14)).toBe(100)
    expect(pointsToThreshold(9.42)).toBeCloseTo(0.58)
    expect(pointsToThreshold(12)).toBe(0)
  })

  it('moyenne pondérée de l’UE1.3 de la maquette : 188,40 ÷ 20 = 9,42', () => {
    const result = ueWeightedSum([
      { average: 9.4, coefficient: 6 },
      { average: 10, coefficient: 4 },
      { average: 12, coefficient: 2 },
      { average: 8.5, coefficient: 8 },
      { average: null, coefficient: 3 },
    ])
    expect(result.points).toBeCloseTo(188.4)
    expect(result.coefficients).toBe(20)
    expect(result.average).toBeCloseTo(9.42)
  })
})

describe('evaluationStatusKind', () => {
  it.each([
    ['NOTE', 'note'],
    ['ABS', 'absent'],
    ['ABJ', 'abj'],
    ['ATT', 'attente'],
    ['DISP', 'dispense'],
  ] as const)('%s → %s', (status, kind) => {
    expect(evaluationStatusKind({ grade: { status, score: null, maxScore: 20 } })).toBe(kind)
  })
})
