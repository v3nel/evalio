import { fireEvent, screen } from '@testing-library/react-native'
import { StyleSheet } from 'react-native'
import { palette } from '@evalio/shared'
import { getUeDetail, listUeSummaries, MOCK_SEMESTERS } from '@evalio/shared/mock'
import { ScorePill, StatusChip } from '@/components/grades'
import { UeCard } from '@/components/rows'
import { NewGradeSheet, SemesterSheet } from '@/components/sheets'
import { SimulationCard } from '@/components/SimulationCard'
import { renderWithTheme } from '@/test/render'
import { colors } from '@/theme/tokens'

function backgroundOf(testID: string): string | undefined {
  return StyleSheet.flatten(screen.getByTestId(testID).props.style)?.backgroundColor as string
}

describe('ScorePill', () => {
  it.each([
    [18, palette.successSoft, palette.success, 'au-dessus de 12'],
    [12, palette.successSoft, palette.success, 'au-dessus de 12'],
    [11.2, palette.warningSoft, palette.warning, 'entre 10 et 12'],
    [10, palette.warningSoft, palette.warning, 'entre 10 et 12'],
    [9.4, palette.dangerSoft, palette.danger, 'sous le seuil de 10'],
  ])('%s → fond %s, texte %s', async (score, bg, fg, toneLabel) => {
    await renderWithTheme(<ScorePill score={score} testID="pill" />)
    expect(backgroundOf('pill')).toBe(bg)
    const text = screen.getByText(
      new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2 }).format(score),
    )
    expect(StyleSheet.flatten(text.props.style).color).toBe(fg)
    expect(screen.getByTestId('pill').props.accessibilityLabel).toContain(toneLabel)
  })

  it('affiche un tiret neutre sans note (absence justifiée)', async () => {
    await renderWithTheme(<ScorePill score={null} status="ABJ" testID="pill" />)
    expect(screen.getByText('—')).toBeOnTheScreen()
    expect(backgroundOf('pill')).toBe(palette.surface)
    expect(screen.getByLabelText('Pas de note')).toBeOnTheScreen()
  })

  it('utilise la palette sombre en thème sombre', async () => {
    await renderWithTheme(<ScorePill score={15} testID="pill" />, 'dark')
    expect(backgroundOf('pill')).toBe(colors.dark.successSoft)
  })
})

describe('StatusChip', () => {
  it('libellés français des statuts', async () => {
    await renderWithTheme(
      <>
        <StatusChip kind="validee" />
        <StatusChip kind="non_validee" colored />
        <StatusChip kind="abj" />
        <StatusChip kind="nouveau" />
      </>,
    )
    for (const label of ['Validée', 'Non validée', 'Absence justifiée', 'Nouveau']) {
      expect(screen.getByText(label)).toBeOnTheScreen()
    }
    expect(StyleSheet.flatten(screen.getByText('Non validée').props.style).color).toBe(
      palette.danger,
    )
  })
})

describe('UeCard', () => {
  const [ue11, , ue13] = listUeSummaries('s1-2026')

  it('affiche code, moyenne colorée, barre vers 10/20 et statut', async () => {
    const onPress = jest.fn()
    await renderWithTheme(<UeCard ue={ue11} onPress={onPress} />)
    expect(screen.getByText('UE1.1')).toBeOnTheScreen()
    expect(screen.getByText('13,50')).toBeOnTheScreen()
    expect(screen.getByText('Validée')).toBeOnTheScreen()
    const bar = StyleSheet.flatten(screen.getByTestId(`ue-progress-${ue11.id}`).props.style)
    expect(bar.width).toBe('100%')
    expect(bar.backgroundColor).toBe(palette.success)
    await fireEvent.press(screen.getByRole('button'))
    expect(onPress).toHaveBeenCalled()
  })

  it('UE sous le seuil : rouge, barre partielle, libellé accessible', async () => {
    await renderWithTheme(<UeCard ue={ue13} onPress={() => undefined} />)
    const bar = StyleSheet.flatten(screen.getByTestId(`ue-progress-${ue13.id}`).props.style)
    expect(bar.backgroundColor).toBe(palette.danger)
    expect(parseFloat(String(bar.width))).toBeCloseTo(94.2, 1)
    expect(screen.getByRole('button').props.accessibilityLabel).toMatch(
      /UE1\.3.*9,42 sur 20, sous le seuil de 10.*Non validée/,
    )
  })
})

describe('feuilles du bas', () => {
  it('« Choisir un semestre » : semestre affiché coché, sélection, Terminé', async () => {
    const onSelect = jest.fn()
    const onClose = jest.fn()
    await renderWithTheme(
      <SemesterSheet
        visible
        semesters={MOCK_SEMESTERS}
        selectedId="s1-2026"
        onSelect={onSelect}
        onClose={onClose}
      />,
    )
    expect(screen.getByText('Choisir un semestre')).toBeOnTheScreen()
    expect(screen.getByText('Semestre affiché')).toBeOnTheScreen()
    const s1 = screen.getByRole('radio', { name: /Semestre 1 · 2026-2027/ })
    expect(s1.props.accessibilityState).toMatchObject({ checked: true })
    await fireEvent.press(screen.getByRole('radio', { name: /Semestre 2 · 2026-2027/ }))
    expect(onSelect).toHaveBeenCalledWith('s2-2026')
    await fireEvent.press(screen.getByRole('button', { name: 'Terminé' }))
    expect(onClose).toHaveBeenCalled()
  })

  it('« Nouvelle note » : une note d’un autre semestre', async () => {
    const onClose = jest.fn()
    await renderWithTheme(
      <NewGradeSheet
        visible
        onClose={onClose}
        items={[
          {
            grade: {
              evaluationId: 'ev-r401',
              moduleId: 'mod-r401',
              moduleCode: 'R4.01',
              moduleTitle: 'Architecture logicielle',
              evaluationTitle: 'Patrons de conception',
              type: 'TP',
              date: '2026-11-20',
              grade: { status: 'NOTE', score: 15.5, maxScore: 20 },
              isNew: true,
            },
            semester: { ...MOCK_SEMESTERS[1], label: 'Semestre 4' },
            otherSemester: true,
          },
        ]}
      />,
    )
    expect(screen.getByText('Nouvelle note en R4.01 Architecture logicielle')).toBeOnTheScreen()
    expect(screen.getByText('Nouveau')).toBeOnTheScreen()
    expect(screen.getByText('Patrons de conception')).toBeOnTheScreen()
    expect(screen.getByText('15,50')).toBeOnTheScreen()
    expect(screen.getByText('Semestre 4')).toBeOnTheScreen()
    expect(
      screen.getByText(
        'Cette note concerne un autre semestre que celui affiché sur votre accueil.',
      ),
    ).toBeOnTheScreen()
    await fireEvent.press(screen.getByRole('button', { name: 'Fermer' }))
    expect(onClose).toHaveBeenCalled()
  })
})

describe('SimulationCard', () => {
  it('« Quelle note me faut-il ? » se déplie et calcule la note minimale', async () => {
    const ue = getUeDetail('ue-1-3')
    if (!ue) throw new Error('UE mock absente')
    await renderWithTheme(<SimulationCard ue={ue} />)
    const toggle = screen.getByRole('button', { name: 'Quelle note me faut-il ?' })
    expect(toggle.props.accessibilityState).toMatchObject({ expanded: false })
    await fireEvent.press(toggle)
    expect(screen.getByText('SAÉ1.03 · Soutenance finale')).toBeOnTheScreen()
    expect(screen.getByText('Pour atteindre 10/20 dans cette UE :')).toBeOnTheScreen()
    expect(screen.getByText('11,40 /20')).toBeOnTheScreen()
    expect(screen.getByText('Les autres moyennes restent inchangées.')).toBeOnTheScreen()
  })
})
