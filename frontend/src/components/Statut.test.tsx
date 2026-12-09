import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Statut } from '@/components/Statut.tsx'

describe('<Statut>', () => {
  it.each([
    ['validee', 'Validée'],
    ['en_cours', 'En cours'],
    ['non_validee', 'Non validée'],
    ['nouveau', 'Nouveau'],
    ['note', 'Noté'],
    ['absent', 'Absent'],
    ['abj', 'Absence justifiée'],
    ['attente', 'En attente'],
    ['dispense', 'Dispensé'],
    ['simulation', 'Simulation'],
  ] as const)('%s affiche « %s »', (kind, label) => {
    render(<Statut kind={kind} />)
    expect(screen.getByText(label)).toHaveAttribute('data-kind', kind)
  })

  it('met « Non validée » en rouge et « Validée » en neutre, texte toujours présent', () => {
    render(
      <>
        <Statut kind="non_validee" />
        <Statut kind="validee" />
      </>,
    )
    expect(screen.getByText('Non validée')).toHaveClass('text-bad')
    expect(screen.getByText('Validée')).toHaveClass('text-muted')
  })

  it('accepte un libellé personnalisé (compteur)', () => {
    render(<Statut kind="count" label="6" />)
    expect(screen.getByText('6')).toBeInTheDocument()
  })
})
