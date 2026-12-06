import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { UeSummary } from '@evalio/shared'
import { UeCard } from '@/components/UeCard.tsx'

const ue13: UeSummary = {
  id: 'ue-1-3',
  code: 'UE1.3',
  title: 'Administrer des systèmes informatiques',
  average: 9.42,
  status: 'non_validee',
  ects: 5,
}

function renderCard(ue: UeSummary) {
  return render(
    <MemoryRouter>
      <UeCard ue={ue} />
    </MemoryRouter>,
  )
}

describe('<UeCard>', () => {
  it('reprend la carte Figma : code, titre, moyenne /20, statut', () => {
    renderCard(ue13)
    const link = screen.getByRole('link', { name: /UE1\.3/ })
    expect(link).toHaveAttribute('href', '/ue/ue-1-3')
    expect(link).toHaveTextContent('Administrer des systèmes informatiques')
    expect(screen.getByText('9,42')).toHaveAttribute('data-tone', 'bad')
    expect(screen.getByText('/20')).toBeInTheDocument()
    expect(screen.getByText('Non validée')).toBeInTheDocument()
  })

  it('colore en ambre entre 10 et 12, en vert à partir de 12', () => {
    const { unmount } = renderCard({ ...ue13, average: 11.2, status: 'en_cours' })
    expect(screen.getByText('11,20')).toHaveAttribute('data-tone', 'warn')
    unmount()
    renderCard({ ...ue13, average: 13.5, status: 'validee' })
    expect(screen.getByText('13,50')).toHaveAttribute('data-tone', 'good')
    expect(screen.getByText('Validée')).toBeInTheDocument()
  })

  it('affiche un tiret sans moyenne', () => {
    renderCard({ ...ue13, average: null, status: 'en_cours' })
    expect(screen.getByText('—')).toHaveAttribute('data-tone', 'neutral')
  })
})
