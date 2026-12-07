import { describe, expect, it } from 'vitest'
import { contrastRatio, darkPalette, palette } from './tokens'

const AA = 4.5

describe('contrastes AA du design system', () => {
  it.each([
    ['textMuted', 'surface'],
    ['textMuted', 'bg'],
    ['text', 'surface'],
    ['primary', 'bg'],
    ['primary', 'primarySoft'],
    ['success', 'successSoft'],
    ['warning', 'warningSoft'],
    ['danger', 'dangerSoft'],
    ['bg', 'brandUm'],
    ['bg', 'primary'],
  ] as const)('%s sur %s ≥ 4,5:1', (fg, bg) => {
    expect(contrastRatio(palette[fg], palette[bg])).toBeGreaterThanOrEqual(AA)
  })

  it('#616975 sur #F6F7F9 vaut environ 5,2:1', () => {
    expect(contrastRatio('#616975', '#F6F7F9')).toBeCloseTo(5.17, 1)
  })

  it('text-subtle (#B6BCC5) est réservé au décor : il échoue en AA', () => {
    expect(contrastRatio(palette.textSubtle, palette.bg)).toBeLessThan(AA)
  })
})

describe('contrastes AA de la variante sombre (mobile)', () => {
  it.each([
    ['text', 'bg'],
    ['text', 'surface'],
    ['textMuted', 'bg'],
    ['textMuted', 'surface'],
    ['primary', 'bg'],
    ['primary', 'primarySoft'],
    ['success', 'successSoft'],
    ['warning', 'warningSoft'],
    ['danger', 'dangerSoft'],
    // Texte des boutons pleins en sombre : fond de page sur `primary`.
    ['bg', 'primary'],
  ] as const)('%s sur %s ≥ 4,5:1', (fg, bg) => {
    expect(contrastRatio(darkPalette[fg], darkPalette[bg])).toBeGreaterThanOrEqual(AA)
  })
})
