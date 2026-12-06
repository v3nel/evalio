import { formatDayMonthYear, formatGradeShort } from './format'
import { moduleKindLabel, VALIDATION_THRESHOLD } from './grade'
import type { UeDetail, UpcomingEvaluation } from './types'

/**
 * Note minimale à obtenir à `upcoming` pour que la moyenne de l'UE atteigne `threshold`, les autres moyennes
 * restant inchangées. Approximation documentée en VEN-288 : la moyenne du module dans l'UE est supposée égale
 * à `(1 - poids) × moyenne actuelle + poids × note`.
 *
 * Renvoie `null` si le calcul est impossible (pas de moyenne actuelle, poids nul, coefficient nul).
 * La valeur peut être > 20 (seuil hors d'atteinte) ou ≤ 0 (seuil déjà assuré) : à l'appelant de l'afficher.
 */
export function requiredGradeForThreshold(
  ue: Pick<UeDetail, 'modules' | 'totalCoefficient'>,
  upcoming: UpcomingEvaluation,
  threshold = VALIDATION_THRESHOLD,
): number | null {
  const current = upcoming.currentModuleAverage
  const weight = upcoming.weightInModule
  if (current == null || weight <= 0 || upcoming.ueCoefficient <= 0) return null

  const otherPoints = ue.modules.reduce((sum, module) => {
    if (module.average == null || module.id === upcoming.moduleId) return sum
    return sum + module.average * module.coefficient
  }, 0)

  const targetPoints = threshold * ue.totalCoefficient
  const neededModuleAverage = (targetPoints - otherPoints) / upcoming.ueCoefficient
  const kept = (1 - weight) * current
  return (neededModuleAverage - kept) / weight
}

export type SimulationOutcome =
  | { kind: 'unknown' }
  | { kind: 'reached'; grade: 0 }
  | { kind: 'possible'; grade: number }
  | { kind: 'out_of_reach'; grade: number }

/** Classe le résultat de `requiredGradeForThreshold` pour l'affichage. */
export function simulationOutcome(required: number | null, maxScore = 20): SimulationOutcome {
  if (required == null || Number.isNaN(required)) return { kind: 'unknown' }
  if (required <= 0) return { kind: 'reached', grade: 0 }
  if (required > maxScore) return { kind: 'out_of_reach', grade: required }
  return { kind: 'possible', grade: required }
}

/** `15 déc. 2026 · 50 % de la SAÉ · Coefficient UE : 8` */
export function formatUpcomingMeta(upcoming: UpcomingEvaluation): string {
  const percent = Math.round(upcoming.weightInModule * 100)
  return `${formatDayMonthYear(upcoming.date)} · ${percent}\u00a0% de la ${moduleKindLabel(upcoming.moduleKind)} · Coefficient UE : ${formatGradeShort(upcoming.ueCoefficient)}`
}
