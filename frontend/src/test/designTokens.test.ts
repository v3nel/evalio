/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { palette } from '@evalio/shared'

const css = readFileSync(join(process.cwd(), 'src/index.css'), 'utf8').toLowerCase()
const lightBlock = css.slice(css.indexOf(':root {'), css.indexOf('.dark {'))

describe('tokens CSS alignés sur la palette Figma', () => {
  it.each([
    ['--ink', palette.text],
    ['--muted', palette.textMuted],
    ['--brand', palette.primary],
    ['--brand-soft', palette.primarySoft],
    ['--ent', palette.brandUm],
    ['--canvas', palette.surface],
    ['--surface', palette.bg],
    ['--line', palette.border],
    ['--good', palette.success],
    ['--warn', palette.warning],
    ['--bad', palette.danger],
  ])('%s = %s', (token, hex) => {
    expect(lightBlock).toContain(`${token}: ${hex.toLowerCase()};`)
  })
})
