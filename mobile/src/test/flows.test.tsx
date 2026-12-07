import { renderRouter, screen, fireEvent, waitFor } from 'expo-router/testing-library'
import { problemResponse } from '@evalio/shared/mock'
import { setDefaultServices } from '@/services/services'
import { createFakeBackend, type FakeBackend } from '@/test/fakeBackend'

jest.mock('react-native-safe-area-context', () => {
  const actual = jest.requireActual('react-native-safe-area-context')
  const { safeAreaMetrics: metrics } = jest.requireActual('@/test/render')
  return {
    ...actual,
    useSafeAreaInsets: () => metrics.insets,
    useSafeAreaFrame: () => metrics.frame,
  }
})

let backend: FakeBackend

async function startApp(initialUrl = '/') {
  setDefaultServices(backend.services)
  return renderRouter('./src/app', { initialUrl })
}

/** Ferme la feuille « Nouvelle note » ouverte au lancement (une note `isNew` dans les données mock). */
async function closeNewGradeSheet() {
  const sheet = await screen.findByTestId('feuille-nouvelle-note')
  expect(sheet).toBeOnTheScreen()
  await fireEvent.press(screen.getByRole('button', { name: 'Fermer' }))
  await waitFor(() => expect(screen.queryByTestId('feuille-nouvelle-note')).toBeNull())
}

afterEach(() => {
  setDefaultServices(undefined)
})

describe('parcours principal (faux backend HTTP + vrai client partagé)', () => {
  it('sans session : écran de connexion', async () => {
    backend = createFakeBackend({ authenticated: false })
    const router = await startApp()
    expect(await screen.findByText('Votre parcours,\nen clair.')).toBeOnTheScreen()
    expect(router.getPathname()).toBe('/connexion')
    expect(screen.getByRole('button', { name: 'Se connecter avec l’ENT' })).toBeOnTheScreen()
    expect(backend.requests()).toContain('https://evalio.test/api/me')
  })

  it('« Se connecter » ouvre la connexion ENT (WebView CAS) en mode http', async () => {
    backend = createFakeBackend({ authenticated: false })
    const router = await startApp()
    await fireEvent.press(await screen.findByRole('button', { name: 'Se connecter avec l’ENT' }))
    await waitFor(() => expect(router.getPathname()).toBe('/connexion-ent'))
    expect(screen.getByText('Connexion ENT')).toBeOnTheScreen()
  })

  it('accueil, nouvelle note, détail UE puis détail ressource', async () => {
    backend = createFakeBackend()
    const router = await startApp()

    expect(await screen.findByText('Bonjour Camille')).toBeOnTheScreen()
    await closeNewGradeSheet()

    expect(screen.getByText('12,37')).toBeOnTheScreen()
    expect(screen.getByText('5 sur 6')).toBeOnTheScreen()
    expect(screen.getByText('Mes UE')).toBeOnTheScreen()
    expect(screen.getByText('Dernières notes')).toBeOnTheScreen()
    expect(
      screen.getByRole('button', { name: /Semestre affiché : Semestre 1 2026-2027/ }),
    ).toBeOnTheScreen()

    await fireEvent.press(screen.getByTestId('ue-card-ue-1-3'))
    expect(await screen.findByText('Administrer des systèmes informatiques')).toBeOnTheScreen()
    expect(router.getPathname()).toBe('/ue/ue-1-3')
    expect(screen.getByText('Seuil : 10/20 · 0,58 point à gagner')).toBeOnTheScreen()
    expect(screen.getByText('Non validée')).toBeOnTheScreen()
    expect(screen.getByText('Ressources et SAÉs')).toBeOnTheScreen()

    await fireEvent.press(screen.getByTestId('module-row-mod-r103'))
    expect(await screen.findByText('Évaluations')).toBeOnTheScreen()
    expect(router.getPathname()).toBe('/notes/mod-r103')
    expect(screen.getByText('4 sur 6 prises en compte')).toBeOnTheScreen()
    expect(screen.getAllByText('Absence justifiée').length).toBeGreaterThan(0)
  })

  it('la feuille « Nouvelle note » ne revient pas après fermeture', async () => {
    backend = createFakeBackend()
    await startApp()
    await screen.findByText('Bonjour Camille')
    await closeNewGradeSheet()
    expect(screen.queryByTestId('cloche-pastille')).toBeNull()
  })

  it('erreur serveur puis « Réessayer »', async () => {
    backend = createFakeBackend()
    let failures = 2
    backend.override('/api/me/dashboard', () =>
      failures-- > 0 ? problemResponse(500, 'INTERNAL', 'Erreur interne') : undefined,
    )
    await startApp()
    expect(await screen.findByText('Une erreur est survenue')).toBeOnTheScreen()
    await fireEvent.press(screen.getByRole('button', { name: 'Réessayer' }))
    expect(await screen.findByText('12,37')).toBeOnTheScreen()
  })

  it('compte sans dossier ScoDoc : écran dédié', async () => {
    backend = createFakeBackend()
    backend.override('/api/me', () => problemResponse(404, 'STUDENT_NOT_FOUND', 'Aucun étudiant'))
    await startApp()
    expect(await screen.findByText('Aucun dossier étudiant trouvé')).toBeOnTheScreen()
  })

  it('session expirée (401) : retour à la connexion avec message', async () => {
    backend = createFakeBackend()
    const router = await startApp()
    await screen.findByText('Bonjour Camille')
    await closeNewGradeSheet()
    backend.setAuthenticated(false)
    await fireEvent.press(screen.getByTestId('ue-card-ue-1-1'))
    expect(
      await screen.findByText('Votre session a expiré. Reconnectez-vous pour voir vos notes.'),
    ).toBeOnTheScreen()
    expect(router.getPathname()).toBe('/connexion')
  })

  it('déconnexion depuis le profil', async () => {
    backend = createFakeBackend()
    const router = await startApp()
    await screen.findByText('Bonjour Camille')
    await closeNewGradeSheet()
    await fireEvent.press(screen.getByTestId('onglet-profil'))
    await fireEvent.press(await screen.findByRole('button', { name: 'Se déconnecter' }))
    expect(await screen.findByText('Vous êtes déconnecté·e.')).toBeOnTheScreen()
    expect(router.getPathname()).toBe('/connexion')
    expect(backend.cookies.clear).toHaveBeenCalled()
    const logout = backend.fetch.mock.calls.find(([url]) => url.endsWith('/api/auth/logout'))
    expect(logout?.[1]).toMatchObject({
      method: 'POST',
      headers: expect.objectContaining({ 'X-XSRF-TOKEN': 'jeton-csrf' }),
    })
  })

  it('choix du semestre depuis la puce de l’accueil', async () => {
    backend = createFakeBackend()
    await startApp()
    await screen.findByText('Bonjour Camille')
    await closeNewGradeSheet()
    await fireEvent.press(screen.getByRole('button', { name: /Changer de semestre/ }))
    await fireEvent.press(await screen.findByRole('radio', { name: /Semestre 2 · 2026-2027/ }))
    await fireEvent.press(screen.getByRole('button', { name: 'Terminé' }))
    expect(await screen.findByText('Aucune UE pour ce semestre')).toBeOnTheScreen()
    expect(screen.getByText('S2 · 2026-2027')).toBeOnTheScreen()
  })

  it('onglets déduits : Notes et UE', async () => {
    backend = createFakeBackend()
    await startApp()
    await screen.findByText('Bonjour Camille')
    await closeNewGradeSheet()
    await fireEvent.press(screen.getByTestId('onglet-notes'))
    expect(await screen.findByText('Mes notes')).toBeOnTheScreen()
    expect(await screen.findByText('Ressources')).toBeOnTheScreen()
    expect(screen.getByText('SAÉs')).toBeOnTheScreen()
    await fireEvent.press(screen.getByTestId('onglet-ue'))
    expect(await screen.findByText('Mes UE')).toBeOnTheScreen()
    expect(await screen.findByText('Administrer des systèmes informatiques')).toBeOnTheScreen()
  })
})
