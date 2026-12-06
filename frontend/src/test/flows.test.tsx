import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { browser } from '@/lib/browser.ts'
import { createFakeBackend, json, problem } from '@/test/fakeBackend.ts'
import { renderApp } from '@/test/renderApp.tsx'

/** Moyenne du semestre affichée dans le bandeau de synthèse du tableau de bord. */
async function findSemesterAverage(text = '12,37') {
  const band = await screen.findByRole('region', { name: 'Synthèse du semestre' })
  return within(band).getByText(text)
}

describe('parcours principal (API HTTP simulée)', () => {
  it('non connecté : redirige vers la page de connexion', async () => {
    const backend = createFakeBackend({ authenticated: false })
    renderApp(backend.api, '/ue/ue-1-3')

    expect(await screen.findByRole('heading', { name: 'Bienvenue sur Evalio' })).toBeInTheDocument()
    expect(screen.queryByText('Administrer des systèmes informatiques')).not.toBeInTheDocument()
    expect(screen.queryByText(/session a expiré/)).not.toBeInTheDocument()
  })

  it('le bouton ENT redirige vers le CAS avec le chemin demandé', async () => {
    const backend = createFakeBackend({ authenticated: false })
    renderApp(backend.api, '/notes')

    const button = await screen.findByRole('button', { name: /Se connecter avec l’ENT/ })
    await userEvent.click(button)
    expect(backend.openLoginUrl).toHaveBeenCalledWith('/api/auth/cas/login?redirect=%2Fnotes')
    expect(screen.getByRole('button', { name: /Redirection vers l’ENT/ })).toBeDisabled()
  })

  it('affiche l’erreur CAS de /connexion?error=cas', async () => {
    const backend = createFakeBackend({ authenticated: false })
    renderApp(backend.api, '/connexion?error=cas')

    expect(await screen.findByRole('alert')).toHaveTextContent('La connexion avec l’ENT a échoué')
  })

  it('tableau de bord rendu depuis l’API puis navigation UE → ressource', async () => {
    const user = userEvent.setup()
    const backend = createFakeBackend()
    renderApp(backend.api, '/')

    expect(await screen.findByRole('heading', { level: 1, name: 'Tableau de bord' })).toBeVisible()
    expect(screen.getByText('Bonjour Camille, voici où vous en êtes ce semestre.')).toBeVisible()
    expect(await findSemesterAverage()).toBeVisible()
    expect(screen.getByText('5 sur 6')).toBeVisible()
    expect(screen.getByText('Un cap à franchir en UE1.3')).toBeVisible()
    expect(screen.getByText(/Il vous manque 0,58 point pour atteindre/)).toBeVisible()
    expect(screen.getByRole('link', { name: '2 nouvelles notes' })).toBeVisible()
    expect(backend.requests()).toContain('/api/me/dashboard?semesterId=s1-2026')

    await user.click(screen.getByRole('link', { name: /UE1\.3/ }))
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Administrer des systèmes informatiques',
      }),
    ).toBeVisible()
    expect(screen.getByText(/188,40 points ÷ 20 coefficients = 9,42\/20/)).toBeVisible()
    const simulator = screen.getByRole('region', { name: 'Quelle note me faut-il ?' })
    expect(within(simulator).getByText('11,40')).toBeVisible()

    const table = screen.getByRole('table', { name: /Ressources et SAÉs/ })
    await user.click(within(table).getByRole('link', { name: /architecture des ordinateurs/i }))
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: /architecture des ordinateurs/i,
      }),
    ).toBeVisible()
    expect(screen.getByRole('navigation', { name: 'Fil d’Ariane' })).toHaveTextContent('Mes notes')
    const evaluations = screen.getByRole('table', { name: /Évaluations de R1\.03/ })
    expect(within(evaluations).getAllByRole('row')).toHaveLength(7)
    expect(within(evaluations).getByText('Absence justifiée')).toBeVisible()
  })

  it('erreur serveur : état d’erreur puis nouvel essai réussi', async () => {
    const user = userEvent.setup()
    const backend = createFakeBackend()
    let fail = true
    backend.override('/api/me/dashboard', () =>
      fail ? problem(500, 'INTERNAL', 'Erreur interne') : undefined,
    )
    renderApp(backend.api, '/')

    expect(await screen.findByRole('heading', { name: 'Une erreur est survenue' })).toBeVisible()
    fail = false
    await user.click(screen.getByRole('button', { name: 'Réessayer' }))
    expect(await findSemesterAverage()).toBeVisible()
  })

  it('état vide : semestre sans notes', async () => {
    const backend = createFakeBackend()
    window.sessionStorage.setItem('evalio.semester', 's2-2026')
    renderApp(backend.api, '/')

    expect(await screen.findByText('Pas encore de notes pour ce semestre')).toBeVisible()
  })

  it('liste des notes vide', async () => {
    const backend = createFakeBackend()
    backend.override('/api/me/ressources', () => json(200, []))
    renderApp(backend.api, '/notes')

    expect(await screen.findByText('Aucune note publiée pour ce semestre')).toBeVisible()
  })

  it('session expirée en cours de navigation : retour à la connexion', async () => {
    const backend = createFakeBackend()
    backend.override('/api/me/ressources', () => problem(401, 'UNAUTHENTICATED'))
    renderApp(backend.api, '/notes')

    expect(await screen.findByRole('heading', { name: 'Bienvenue sur Evalio' })).toBeVisible()
    expect(screen.getByRole('status')).toHaveTextContent('Votre session a expiré')
  })

  it('UE introuvable : page 404 dans le layout', async () => {
    const backend = createFakeBackend()
    renderApp(backend.api, '/ue/inconnue')
    expect(await screen.findByRole('heading', { name: 'Page introuvable' })).toBeVisible()
    expect(screen.getByRole('navigation', { name: 'Navigation principale' })).toBeInTheDocument()
  })

  it('compte ENT sans étudiant ScoDoc', async () => {
    const backend = createFakeBackend()
    backend.override('/api/me', () => problem(404, 'STUDENT_NOT_FOUND'))
    renderApp(backend.api, '/')
    expect(
      await screen.findByRole('heading', { name: 'Aucun dossier étudiant trouvé' }),
    ).toBeVisible()
  })

  it('déconnexion : POST /api/auth/logout avec CSRF puis page de connexion', async () => {
    const user = userEvent.setup()
    const backend = createFakeBackend()
    renderApp(backend.api, '/parametres')

    await user.click(await screen.findByRole('button', { name: 'Se déconnecter' }))
    expect(await screen.findByText('Vous êtes déconnecté·e d’Evalio.')).toBeVisible()
    const logout = backend.fetch.mock.calls.find(([url]) => url === '/api/auth/logout')
    expect(logout?.[1]).toMatchObject({ method: 'POST', credentials: 'include' })
    expect((logout?.[1]?.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('csrf-token')
  })

  it('déconnexion avec CAS : redirection pleine page vers X-Cas-Logout-Url', async () => {
    const user = userEvent.setup()
    const assign = vi.spyOn(browser, 'assign').mockImplementation(() => {})
    const casLogoutUrl = 'https://cas.example.fr/cas/logout?service=https%3A%2F%2Fevalio.test%2F'
    const backend = createFakeBackend({ casLogoutUrl })
    renderApp(backend.api, '/parametres')

    await user.click(await screen.findByRole('button', { name: 'Se déconnecter' }))
    await waitFor(() => expect(assign).toHaveBeenCalledWith(casLogoutUrl))
  })

  it('recherche au clavier', async () => {
    const user = userEvent.setup()
    const backend = createFakeBackend()
    renderApp(backend.api, '/')
    await findSemesterAverage()

    const [search] = screen.getAllByRole('combobox', { name: /Rechercher/ })
    await user.type(search, 'archi')
    expect(await screen.findByRole('option', { name: /R1\.03/ })).toBeVisible()
    await user.keyboard('{ArrowDown}{Enter}')
    await waitFor(() =>
      expect(
        screen.getByRole('heading', { level: 1, name: /architecture des ordinateurs/i }),
      ).toBeVisible(),
    )
  })
})
