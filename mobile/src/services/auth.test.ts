import { getDashboard } from '@evalio/shared/mock'
import { collectNewGrades } from '@/features/newGrades'
import { classifyCasNavigation, mobileCasLoginUrl } from '@/services/casFlow'
import {
  type CookieBridge,
  createCookieFetch,
  createCookieJar,
  SESSION_COOKIE,
} from '@/services/cookies'

const API = 'https://evalio.example.fr'

describe('connexion CAS dans la WebView', () => {
  it('URL de départ : redirect interne validé comme côté backend', () => {
    expect(mobileCasLoginUrl(API)).toBe(`${API}/api/auth/cas/login?redirect=%2F`)
  })

  it.each([
    ['https://cas.umontpellier.fr/cas/login?service=x', 'continue'],
    [`${API}/api/auth/cas/login?redirect=%2F`, 'continue'],
    [`${API}/login/cas?ticket=ST-1`, 'continue'],
    [`${API}/connexion?error=cas`, 'failure'],
    [`${API}/`, 'success'],
    ['evalio://auth?ok=1', 'success'],
    ['https://evalio.example.fr.pirate.test/', 'continue'],
  ])('%s → %s', (url, expected) => {
    expect(classifyCasNavigation(url, API)).toBe(expected)
  })
})

function fakeBridge(webCookies: Record<string, string>) {
  const native = new Map<string, string>()
  const bridge: CookieBridge & { native: Map<string, string> } = {
    native,
    getCookies: jest.fn(async () => Object.fromEntries(native)),
    importWebViewCookies: jest.fn(async () => {
      for (const [name, value] of Object.entries(webCookies)) native.set(name, value)
      return Object.keys(webCookies)
    }),
    clearAll: jest.fn(async () => {
      native.clear()
    }),
  }
  return bridge
}

describe('pont de cookies WebView → fetch', () => {
  it('recopie la session de la WebView vers le magasin de fetch', async () => {
    const bridge = fakeBridge({ [SESSION_COOKIE]: 'abc', 'XSRF-TOKEN': 'tok' })
    const jar = createCookieJar(API, bridge, 'ios')
    await expect(jar.importFromWebView()).resolves.toBe(true)
    expect(bridge.importWebViewCookies).toHaveBeenCalledWith(API)
    await jar.refresh()
    expect(jar.read('XSRF-TOKEN')).toBe('tok')
  })

  it('pas de cookie de session après le CAS : échec', async () => {
    const jar = createCookieJar(API, fakeBridge({ 'XSRF-TOKEN': 'tok' }), 'ios')
    await expect(jar.importFromWebView()).resolves.toBe(false)
  })

  it('sans module natif (Expo Go) : iOS échoue, Android s’appuie sur le magasin partagé', async () => {
    await expect(createCookieJar(API, null, 'ios').importFromWebView()).resolves.toBe(false)
    await expect(createCookieJar(API, null, 'android').importFromWebView()).resolves.toBe(true)
  })

  it('déconnexion : efface les cookies et le cache', async () => {
    const bridge = fakeBridge({ [SESSION_COOKIE]: 'abc' })
    const jar = createCookieJar(API, bridge, 'ios')
    await jar.importFromWebView()
    await jar.refresh()
    expect(jar.read(SESSION_COOKIE)).toBe('abc')
    await jar.clear()
    expect(bridge.clearAll).toHaveBeenCalled()
    expect(jar.read(SESSION_COOKIE)).toBeNull()
  })

  it('fetch : lit XSRF-TOKEN dans Set-Cookie quand le module natif manque', async () => {
    const jar = createCookieJar(API, null, 'android')
    const doFetch = createCookieFetch(
      jar,
      async () =>
        new Response(null, { status: 204, headers: { 'Set-Cookie': 'XSRF-TOKEN=xyz; Path=/' } }),
    )
    await doFetch(`${API}/api/auth/csrf`)
    expect(jar.read('XSRF-TOKEN')).toBe('xyz')
  })
})

describe('nouvelles notes', () => {
  it('collecte les notes isNew sans doublon et repère les autres semestres', () => {
    const s1 = getDashboard('s1-2026')
    const items = collectNewGrades([s1, s1], 's2-2026')
    expect(items.length).toBe(s1.recentGrades.filter((grade) => grade.isNew).length)
    expect(items.every((item) => item.otherSemester)).toBe(true)
    expect(collectNewGrades([s1], 's1-2026').every((item) => !item.otherSemester)).toBe(true)
  })
})
