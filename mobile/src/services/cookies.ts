import { Platform } from 'react-native'
import { type CookieReader, type FetchLike, XSRF_COOKIE } from '@evalio/shared'
import nativeCookies, { type EvalioCookiesNativeModule } from '../../modules/evalio-cookies'

/** Cookie de session posé par Spring (`server.servlet.session.cookie.name`, backend/application.yml). */
export const SESSION_COOKIE = 'EVALIO_SESSION'

/** Sous-ensemble du module natif local `modules/evalio-cookies` (injectable dans les tests). */
export type CookieBridge = EvalioCookiesNativeModule

export interface CookieJar {
  /** Lecture synchrone (cache) pour le client partagé : sert au jeton CSRF `XSRF-TOKEN`. */
  read: CookieReader
  /** Recharge le cache depuis le magasin natif utilisé par `fetch`. */
  refresh: () => Promise<void>
  /** Mémorise un cookie vu dans un en-tête `Set-Cookie` (repli quand le module natif manque). */
  remember: (name: string, value: string) => void
  /**
   * Après le login CAS dans la WebView : rend la session visible de `fetch`. Renvoie `false` si c'est
   * impossible sur cet appareil (iOS sans module natif).
   */
  importFromWebView: () => Promise<boolean>
  /** Déconnexion : vide les cookies de l'API (fetch) et de la WebView (session ENT). */
  clear: () => Promise<void>
}

/**
 * Pont entre les deux magasins de cookies natifs :
 * - Android : la WebView et `fetch` (OkHttp) partagent `android.webkit.CookieManager` ;
 * - iOS : la WebView (WKWebView, `WKHTTPCookieStore`) et `fetch` (NSURLSession, `NSHTTPCookieStorage`) sont
 *   séparés ; on recopie donc les cookies de l'origine de l'API après le login.
 */
export function createCookieJar(
  baseUrl: string,
  bridge: CookieBridge | null = nativeCookies,
  os: string = Platform.OS,
): CookieJar {
  const cache = new Map<string, string>()

  return {
    read: (name) => cache.get(name) ?? null,
    remember: (name, value) => {
      cache.set(name, value)
    },
    async refresh() {
      if (!bridge || !baseUrl) return
      try {
        const cookies = await bridge.getCookies(baseUrl)
        cache.clear()
        for (const [name, value] of Object.entries(cookies)) cache.set(name, value)
      } catch {
        // Magasin indisponible : on garde le cache.
      }
    },
    async importFromWebView() {
      if (!bridge) {
        // Android partage nativement le magasin WebView / OkHttp ; iOS ne peut pas sans le module.
        return os === 'android'
      }
      const names = await bridge.importWebViewCookies(baseUrl)
      return names.includes(SESSION_COOKIE)
    },
    async clear() {
      cache.clear()
      await bridge?.clearAll().catch(() => undefined)
    },
  }
}

const XSRF_IN_HEADER = new RegExp(`(?:^|[,;\\s])${XSRF_COOKIE}=([^;,\\s]*)`)

/**
 * `fetch` natif + synchronisation du cache de cookies après chaque réponse, pour que le client partagé lise
 * `XSRF-TOKEN` de façon synchrone. Les cookies eux-mêmes sont envoyés par la pile réseau native.
 */
export function createCookieFetch(
  jar: CookieJar,
  baseFetch: FetchLike = (input, init) => globalThis.fetch(input, init),
): FetchLike {
  return async (input, init) => {
    const response = await baseFetch(input, init)
    const header = response.headers?.get?.('set-cookie')
    const match = header ? XSRF_IN_HEADER.exec(header) : null
    if (match) jar.remember(XSRF_COOKIE, decodeURIComponent(match[1]))
    await jar.refresh()
    return response
  }
}
