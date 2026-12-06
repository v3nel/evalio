/** Formatage français (virgule décimale, dates courtes) partagé web et mobile. */

const PARIS = 'Europe/Paris'

const numberFr = new Intl.NumberFormat('fr-FR', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

const numberFrShort = new Intl.NumberFormat('fr-FR', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
})

/** Espace insécable fine/normale insérée par Intl → espace insécable simple, stable dans les tests et l'UI. */
function normalizeSpaces(value: string): string {
  return value.replace(/[\u202f\u00a0]/g, '\u00a0')
}

/** `12.37` → `12,37` ; `null` → `—`. */
export function formatGrade(value: number | null | undefined): string {
  if (value == null || Number.isNaN(value)) return '—'
  return normalizeSpaces(numberFr.format(value))
}

/** `6` → `6`, `1.5` → `1,5`. */
export function formatGradeShort(value: number | null | undefined): string {
  if (value == null || Number.isNaN(value)) return '—'
  return normalizeSpaces(numberFrShort.format(value))
}

/** `0.58` → `0,58 point`, `2.4` → `2,40 points` (singulier sous 2 en français). */
export function formatPoints(value: number): string {
  const unit = Math.abs(value) < 2 ? 'point' : 'points'
  return `${formatGrade(value)} ${unit}`
}

/**
 * Lit une date ISO. Une date seule (`2026-11-20`, `LocalDate` côté Java) est interprétée comme un jour civil,
 * sans décalage de fuseau ; un instant (`2026-11-20T14:32:00Z`) garde son heure.
 */
function parseIso(iso: string): { date: Date; dateOnly: boolean } | null {
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso)
  if (dateOnly) {
    const [, y, m, d] = dateOnly
    return { date: new Date(Date.UTC(Number(y), Number(m) - 1, Number(d))), dateOnly: true }
  }
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? null : { date, dateOnly: false }
}

function formatDate(iso: string | null | undefined, options: Intl.DateTimeFormatOptions): string {
  if (!iso) return '—'
  const parsed = parseIso(iso)
  if (!parsed) return '—'
  return new Intl.DateTimeFormat('fr-FR', {
    ...options,
    timeZone: parsed.dateOnly ? 'UTC' : PARIS,
  }).format(parsed.date)
}

/** `2026-11-20` → `20 nov.` */
export function formatDayMonth(iso: string | null | undefined): string {
  return formatDate(iso, { day: 'numeric', month: 'short' })
}

/** `2026-11-20` → `20 nov. 2026` */
export function formatDayMonthYear(iso: string | null | undefined): string {
  return formatDate(iso, { day: 'numeric', month: 'short', year: 'numeric' })
}

/** `2026-11-20` → `novembre` */
export function formatMonth(iso: string | null | undefined): string {
  return formatDate(iso, { month: 'long' })
}

/** `2026-11-20T14:32:00+01:00` → `Mis à jour le 20 nov. à 14:32` (heure de Paris). */
export function formatUpdatedAt(iso: string | null | undefined): string {
  if (!iso) return 'Pas encore synchronisé avec ScoDoc'
  const day = formatDate(iso, { day: 'numeric', month: 'short' })
  const time = formatDate(iso, { hour: '2-digit', minute: '2-digit' })
  if (day === '—') return 'Pas encore synchronisé avec ScoDoc'
  return `Mis à jour le ${day} à ${time}`
}

/** Première lettre en majuscule (`novembre` → `Novembre`). */
export function capitalize(value: string): string {
  return value.charAt(0).toLocaleUpperCase('fr-FR') + value.slice(1)
}

/** Accord simple : `plural(1, 'évaluation')` → `1 évaluation`, `plural(4, …)` → `4 évaluations`. */
export function plural(count: number, singular: string, pluralForm = `${singular}s`): string {
  return `${count} ${count > 1 ? pluralForm : singular}`
}
