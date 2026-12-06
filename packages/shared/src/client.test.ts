import { describe, expect, it, vi } from 'vitest'
import { createHttpApi } from './api'
import { createHttpClient, XSRF_HEADER } from './client'
import { casLoginUrl, safeRedirectPath } from './endpoints'
import { ApiError, isNotFound, isStudentNotFound, isUnauthorized } from './errors'

type Call = { url: string; init: RequestInit }

function json(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  })
}

function fakeServer(handler: (call: Call) => Response | Promise<Response>) {
  const calls: Call[] = []
  const fetch = vi.fn(async (url: string, init: RequestInit = {}) => {
    const call = { url, init }
    calls.push(call)
    return handler(call)
  })
  return { fetch, calls }
}

function header(call: Call, name: string): string | undefined {
  return (call.init.headers as Record<string, string> | undefined)?.[name]
}

describe('createHttpClient', () => {
  it('préfixe la base, envoie les cookies et décode le JSON', async () => {
    const { fetch, calls } = fakeServer(() => json(200, { firstName: 'Camille' }))
    const client = createHttpClient({
      baseUrl: 'https://evalio.test/',
      fetch,
      readCookie: () => null,
    })

    await expect(client.get('/api/me')).resolves.toEqual({ firstName: 'Camille' })
    expect(calls[0].url).toBe('https://evalio.test/api/me')
    expect(calls[0].init.credentials).toBe('include')
    expect(header(calls[0], XSRF_HEADER)).toBeUndefined()
  })

  it('recopie le cookie XSRF-TOKEN dans X-XSRF-TOKEN sur les requêtes non sûres', async () => {
    const { fetch, calls } = fakeServer(() => json(200, { theme: 'dark', notifyOnNewGrade: true }))
    const client = createHttpClient({
      fetch,
      readCookie: (name) => (name === 'XSRF-TOKEN' ? 'tok' : null),
    })

    await client.patch('/api/me/settings', { theme: 'dark' })
    expect(calls).toHaveLength(1)
    expect(calls[0].init.method).toBe('PATCH')
    expect(header(calls[0], XSRF_HEADER)).toBe('tok')
    expect(header(calls[0], 'Content-Type')).toBe('application/json')
    expect(calls[0].init.body).toBe('{"theme":"dark"}')
  })

  it('amorce le cookie via /api/auth/csrf s’il est absent', async () => {
    let cookie: string | null = null
    const { fetch, calls } = fakeServer(({ url }) => {
      if (url.endsWith('/api/auth/csrf')) {
        cookie = 'fresh'
        return new Response(null, { status: 204 })
      }
      return new Response(null, { status: 204 })
    })
    const client = createHttpClient({ fetch, readCookie: () => cookie })

    await client.post('/api/auth/logout')
    expect(calls.map((call) => call.url)).toEqual(['/api/auth/csrf', '/api/auth/logout'])
    expect(header(calls[1], XSRF_HEADER)).toBe('fresh')
  })

  it('rejoue une fois après un 403 CSRF avec un jeton neuf', async () => {
    let cookie = 'stale'
    let attempts = 0
    const { fetch, calls } = fakeServer(({ url }) => {
      if (url.endsWith('/api/auth/csrf')) {
        cookie = 'renewed'
        return new Response(null, { status: 204 })
      }
      attempts += 1
      return attempts === 1
        ? json(403, { status: 403, code: 'CSRF', detail: 'Jeton CSRF invalide' })
        : new Response(null, { status: 204 })
    })
    const client = createHttpClient({ fetch, readCookie: () => cookie })

    await client.post('/api/auth/logout')
    expect(calls.map((call) => header(call, XSRF_HEADER))).toEqual(['stale', undefined, 'renewed'])
  })

  it('transforme un ProblemDetail en ApiError avec code et erreurs de champ', async () => {
    const { fetch } = fakeServer(() =>
      json(400, {
        type: 'urn:evalio:error:validation',
        title: 'Données invalides',
        status: 400,
        detail: 'La requête contient des données invalides.',
        code: 'VALIDATION',
        message: 'La requête contient des données invalides.',
        errors: [{ field: 'theme', message: 'doit correspondre à light|dark|system' }],
      }),
    )
    const client = createHttpClient({ fetch, readCookie: () => 'tok' })

    const error = await client.patch('/api/me/settings', { theme: 'pink' }).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 400, code: 'VALIDATION', title: 'Données invalides' })
    expect((error as ApiError).fieldErrors).toEqual([
      { field: 'theme', message: 'doit correspondre à light|dark|system' },
    ])
  })

  it('signale les 401 et distingue STUDENT_NOT_FOUND d’un 404 classique', async () => {
    const onUnauthorized = vi.fn()
    const { fetch } = fakeServer(({ url }) => {
      if (url === '/api/me') return json(401, { status: 401, code: 'UNAUTHENTICATED' })
      if (url === '/api/me/settings') return json(404, { status: 404, code: 'STUDENT_NOT_FOUND' })
      return json(404, { status: 404, code: 'NOT_FOUND' })
    })
    const client = createHttpClient({ fetch, readCookie: () => null, onUnauthorized })

    const unauthorized = await client.get('/api/me').catch((e: unknown) => e)
    expect(isUnauthorized(unauthorized)).toBe(true)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)

    const student = await client.get('/api/me/settings').catch((e: unknown) => e)
    expect(isStudentNotFound(student)).toBe(true)
    expect(isNotFound(student)).toBe(false)

    const missing = await client.get('/api/me/ues/x').catch((e: unknown) => e)
    expect(isNotFound(missing)).toBe(true)
  })

  it('code NETWORK quand le serveur est injoignable', async () => {
    const client = createHttpClient({
      fetch: () => Promise.reject(new TypeError('Failed to fetch')),
      readCookie: () => null,
    })
    await expect(client.get('/api/me')).rejects.toMatchObject({ status: 0, code: 'NETWORK' })
  })
})

describe('createHttpApi', () => {
  it('appelle les routes /api/me/... avec les paramètres encodés', async () => {
    const { fetch, calls } = fakeServer(() => json(200, []))
    const api = createHttpApi({ fetch, readCookie: () => null })

    await api.getDashboard('s 1')
    await api.getUes('s1')
    await api.getUe('ue/1')
    await api.getModules('s1')
    await api.getModule('m1')
    await api.search('  algo ', 's1')
    await api.getSemesters()

    expect(calls.map((call) => call.url)).toEqual([
      '/api/me/dashboard?semesterId=s+1',
      '/api/me/ues?semesterId=s1',
      '/api/me/ues/ue%2F1',
      '/api/me/ressources?semesterId=s1',
      '/api/me/ressources/m1',
      '/api/me/search?q=algo&semesterId=s1',
      '/api/me/semesters',
    ])
  })

  it('ouvre l’URL CAS avec un redirect interne', async () => {
    const openLoginUrl = vi.fn()
    const api = createHttpApi({ fetch: vi.fn(), openLoginUrl })
    const { redirectTo } = await api.loginWithCas('/ue/123')
    expect(redirectTo).toBe('/api/auth/cas/login?redirect=%2Fue%2F123')
    expect(openLoginUrl).toHaveBeenCalledWith(redirectTo)
  })

  it('logout : renvoie l’URL de déconnexion CAS de l’en-tête X-Cas-Logout-Url', async () => {
    let casHeader: string | null =
      'https://cas.example.fr/cas/logout?service=https%3A%2F%2Fevalio.test%2F'
    const { fetch, calls } = fakeServer(() => {
      const headers: Record<string, string> = casHeader ? { 'X-Cas-Logout-Url': casHeader } : {}
      return new Response(null, { status: 204, headers })
    })
    const api = createHttpApi({ fetch, readCookie: () => 'tok' })

    await expect(api.logout()).resolves.toEqual({
      casLogoutUrl: 'https://cas.example.fr/cas/logout?service=https%3A%2F%2Fevalio.test%2F',
    })
    expect(calls[0].init.method).toBe('POST')
    expect(header(calls[0], XSRF_HEADER)).toBe('tok')

    casHeader = null
    await expect(api.logout()).resolves.toEqual({ casLogoutUrl: null })
    casHeader = 'javascript:alert(1)'
    await expect(api.logout()).resolves.toEqual({ casLogoutUrl: null })
  })

  it('récupère l’export RGPD avec son nom de fichier', async () => {
    const { fetch } = fakeServer(
      () =>
        new Response('{"profile":{}}', {
          status: 200,
          headers: {
            'Content-Type': 'application/json',
            'Content-Disposition': 'attachment; filename="evalio-export-2026-12-04.json"',
          },
        }),
    )
    const api = createHttpApi({ fetch, readCookie: () => null })
    const file = await api.exportData()
    expect(file.filename).toBe('evalio-export-2026-12-04.json')
    expect(await file.blob.text()).toBe('{"profile":{}}')
  })
})

describe('redirect', () => {
  it.each([
    ['/', '/'],
    ['/ue/123', '/ue/123'],
    ['/ressources/abc?tab=notes', '/ressources/abc?tab=notes'],
    ['//evil.fr', '/'],
    ['https://evil.fr', '/'],
    ['\\\\evil', '/'],
    ['ue/123', '/'],
    ['/x://y', '/'],
    ['/connexion?error=cas', '/'],
    [null, '/'],
  ])('%s → %s', (input, expected) => {
    expect(safeRedirectPath(input)).toBe(expected)
  })

  it('construit l’URL de login', () => {
    expect(casLoginUrl('', '/notes')).toBe('/api/auth/cas/login?redirect=%2Fnotes')
  })
})
