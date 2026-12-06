/**
 * Palette du design system Evalio (Figma « AppDesign », voir docs/design.md). Le web la recopie dans
 * `frontend/src/index.css` (un test vérifie la cohérence) ; le mobile peut l'importer directement.
 */
export const palette = {
  primary: '#234B8A',
  primarySoft: '#EDF2FA',
  text: '#20242C',
  textMuted: '#616975',
  textSubtle: '#B6BCC5',
  border: '#E4E7EC',
  surface: '#F6F7F9',
  bg: '#FFFFFF',
  success: '#24704D',
  successSoft: '#EDF6F0',
  warning: '#925D12',
  warningSoft: '#FBF3E5',
  danger: '#AF3939',
  dangerSoft: '#FBEFEF',
  /** Bouton de connexion web uniquement (rouge Université de Montpellier). */
  brandUm: '#CE2C43',
} as const

export type PaletteToken = keyof typeof palette

function channel(value: number): number {
  const c = value / 255
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
}

/** Luminance relative WCAG 2.x d'une couleur `#RRGGBB`. */
export function relativeLuminance(hex: string): number {
  const match = /^#?([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})$/i.exec(hex)
  if (!match) throw new Error(`Couleur invalide : ${hex}`)
  const [r, g, b] = match.slice(1).map((part) => channel(parseInt(part, 16)))
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** Rapport de contraste WCAG entre deux couleurs (1 à 21). AA texte normal : ≥ 4,5. */
export function contrastRatio(foreground: string, background: string): number {
  const a = relativeLuminance(foreground)
  const b = relativeLuminance(background)
  const [light, dark] = a > b ? [a, b] : [b, a]
  return (light + 0.05) / (dark + 0.05)
}
