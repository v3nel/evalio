import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Note } from '@/components/Note.tsx'

describe('<Note>', () => {
  it.each([
    [18, '18,00', 'good', 'text-good'],
    [12, '12,00', 'good', 'text-good'],
    [11.99, '11,99', 'warn', 'text-warn'],
    [10, '10,00', 'warn', 'text-warn'],
    [9.99, '9,99', 'bad', 'text-bad'],
    [0, '0,00', 'bad', 'text-bad'],
  ])('%s → %s en %s', (value, text, tone, className) => {
    render(<Note value={value} />)
    const pill = screen.getByText(text)
    expect(pill).toHaveAttribute('data-tone', tone)
    expect(pill).toHaveClass(className)
  })

  it('affiche un tiret (et un libellé lisible) sans note', () => {
    render(<Note value={null} status="ATT" />)
    expect(screen.getByText('—')).toBeInTheDocument()
    expect(screen.getByText('Pas de note')).toHaveClass('sr-only')
  })

  it('montre 0,00 en rouge pour une absence non justifiée', () => {
    render(<Note value={null} status="ABS" />)
    expect(screen.getByText('0,00')).toHaveAttribute('data-tone', 'bad')
  })

  it('ne montre pas de note pour une absence justifiée', () => {
    render(<Note value={14} status="ABJ" />)
    expect(screen.queryByText('14,00')).not.toBeInTheDocument()
  })
})
