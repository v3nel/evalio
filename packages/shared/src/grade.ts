import type {
  Evaluation,
  GradeStatus,
  GradeTone,
  ModuleKind,
  ModuleSummary,
  StatusKind,
  UeValidationStatus,
} from './types'

/** Seuil de validation d'une UE en BUT. */
export const VALIDATION_THRESHOLD = 10
/** Seuil à partir duquel une note est affichée en vert (règle observée dans Figma, non écrite). */
export const GOOD_THRESHOLD = 12

/**
 * Couleur d'une note : vert ≥ 12, ambre 10 ≤ x < 12, rouge < 10. Une absence (ABS) compte 0 donc reste
 * colorée ; ABJ, DISP et ATT n'ont pas de note (neutre).
 */
export function gradeTone(score: number | null | undefined, status?: GradeStatus): GradeTone {
  if (status && status !== 'NOTE' && status !== 'ABS') return 'neutral'
  if (score == null || Number.isNaN(score)) return 'neutral'
  if (score >= GOOD_THRESHOLD) return 'good'
  if (score >= VALIDATION_THRESHOLD) return 'warn'
  return 'bad'
}

/** Libellé textuel de la tonalité, pour ne pas porter l'information par la seule couleur. */
export function gradeToneLabel(tone: GradeTone): string {
  switch (tone) {
    case 'good':
      return 'au-dessus de 12'
    case 'warn':
      return 'entre 10 et 12'
    case 'bad':
      return 'sous le seuil de 10'
    default:
      return ''
  }
}

/** La note compte-t-elle dans la moyenne ? NOTE oui, ABS oui (0/20), ABJ/DISP/ATT non. */
export function isCounted(status: GradeStatus): boolean {
  return status === 'NOTE' || status === 'ABS'
}

/** Note affichable : un score pour NOTE et ABS, rien pour les autres statuts. */
export function displayedScore(grade: {
  status: GradeStatus
  score: number | null
}): number | null {
  if (!isCounted(grade.status)) return null
  if (grade.status === 'ABS') return grade.score ?? 0
  return grade.score
}

export function ueStatus(average: number | null, complete: boolean): UeValidationStatus {
  if (average == null) return 'en_cours'
  if (average < VALIDATION_THRESHOLD) return 'non_validee'
  return complete ? 'validee' : 'en_cours'
}

/** Remplissage de la barre de progression vers 10/20 (Figma : barre pleine dès 10). */
export function progressTowardThreshold(average: number | null): number {
  if (average == null) return 0
  return Math.max(0, Math.min(100, (average / VALIDATION_THRESHOLD) * 100))
}

export function pointsToThreshold(average: number | null): number {
  if (average == null) return VALIDATION_THRESHOLD
  return Math.max(0, VALIDATION_THRESHOLD - average)
}

export function weightedAverage(
  items: { coefficient: number; average: number | null }[],
): number | null {
  let points = 0
  let coeffs = 0
  for (const item of items) {
    if (item.average == null) continue
    points += item.average * item.coefficient
    coeffs += item.coefficient
  }
  if (coeffs === 0) return null
  return points / coeffs
}

/** Détail de la moyenne pondérée d'une UE : Σ(moyenne × coef) ÷ Σ coef des modules notés. */
export function ueWeightedSum(modules: Pick<ModuleSummary, 'coefficient' | 'average'>[]): {
  points: number
  coefficients: number
  average: number | null
} {
  let points = 0
  let coefficients = 0
  for (const module of modules) {
    if (module.average == null) continue
    points += module.average * module.coefficient
    coefficients += module.coefficient
  }
  return { points, coefficients, average: coefficients === 0 ? null : points / coefficients }
}

/** Statut affiché pour une évaluation (chip « Noté », « Absent »…). */
export function evaluationStatusKind(evaluation: Pick<Evaluation, 'grade'>): StatusKind {
  switch (evaluation.grade.status) {
    case 'ABS':
      return 'absent'
    case 'ABJ':
      return 'abj'
    case 'ATT':
      return 'attente'
    case 'DISP':
      return 'dispense'
    default:
      return 'note'
  }
}

export const STATUS_LABELS: Record<StatusKind, string> = {
  validee: 'Validée',
  en_cours: 'En cours',
  non_validee: 'Non validée',
  nouveau: 'Nouveau',
  note: 'Noté',
  absent: 'Absent',
  abj: 'Absence justifiée',
  attente: 'En attente',
  dispense: 'Dispensé',
  simulation: 'Simulation',
  count: '',
}

export const GRADE_STATUS_LABELS: Record<GradeStatus, string> = {
  NOTE: 'Noté',
  ABS: 'Absent',
  ABJ: 'Absence justifiée',
  DISP: 'Dispensé',
  ATT: 'En attente',
}

/** `RESSOURCE` → `ressource`, `SAE` → `SAÉ`. */
export function moduleKindLabel(kind: ModuleKind): string {
  return kind === 'SAE' ? 'SAÉ' : 'ressource'
}
