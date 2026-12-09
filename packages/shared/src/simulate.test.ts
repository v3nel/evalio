import { describe, expect, it } from 'vitest'
import { formatUpcomingMeta, requiredGradeForThreshold, simulationOutcome } from './simulate'
import type { ModuleSummary, UpcomingEvaluation } from './types'

const module = (id: string, coefficient: number, average: number | null): ModuleSummary => ({
  id,
  code: id,
  title: id,
  kind: 'RESSOURCE',
  coefficient,
  average,
  ueContributions: [],
})

const ue13 = {
  totalCoefficient: 20,
  modules: [
    module('r103', 6, 9.4),
    module('r104', 4, 10),
    module('r110', 2, 12),
    module('sae103', 8, 8.5),
  ],
}

const soutenance: UpcomingEvaluation = {
  id: 'up-1',
  label: 'SAÉ1.03 · Soutenance finale',
  date: '2026-12-15',
  moduleId: 'sae103',
  moduleCode: 'SAÉ1.03',
  moduleTitle: 'Installation d’un poste pour le développement',
  moduleKind: 'SAE',
  weightInModule: 0.5,
  ueCoefficient: 8,
  currentModuleAverage: 8.5,
}

describe('simulateur « Quelle note me faut-il ? »', () => {
  it('retrouve le 11,40/20 de la maquette UE1.3', () => {
    expect(requiredGradeForThreshold(ue13, soutenance)).toBeCloseTo(11.4, 5)
  })

  it('renvoie null sans moyenne actuelle ni poids', () => {
    expect(
      requiredGradeForThreshold(ue13, { ...soutenance, currentModuleAverage: null }),
    ).toBeNull()
    expect(requiredGradeForThreshold(ue13, { ...soutenance, weightInModule: 0 })).toBeNull()
  })

  it('classe le résultat', () => {
    expect(simulationOutcome(null)).toEqual({ kind: 'unknown' })
    expect(simulationOutcome(-3)).toEqual({ kind: 'reached', grade: 0 })
    expect(simulationOutcome(11.4)).toEqual({ kind: 'possible', grade: 11.4 })
    expect(simulationOutcome(24).kind).toBe('out_of_reach')
  })

  it('méta de l’évaluation à venir', () => {
    expect(formatUpcomingMeta(soutenance)).toBe(
      '15 déc. 2026 · 50\u00a0% de la SAÉ · Coefficient UE : 8',
    )
  })
})
