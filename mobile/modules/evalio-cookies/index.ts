import { requireOptionalNativeModule } from 'expo'

/**
 * Module natif local (Expo Modules API, compatible Nouvelle Architecture) : pont entre le magasin de cookies de
 * la WebView de connexion et celui de `fetch`. `null` dans Expo Go et dans Jest (il faut un build de
 * développement : `npx expo run:ios` / `run:android`).
 */
export interface EvalioCookiesNativeModule {
  /** Cookies envoyés par `fetch` à cette URL (nom → valeur). */
  getCookies: (url: string) => Promise<Record<string, string>>
  /**
   * iOS : recopie les cookies de WKWebView (domaine de l'URL) dans `HTTPCookieStorage` utilisé par `fetch`.
   * Android : magasin déjà partagé, simple `flush`. Renvoie les noms des cookies disponibles pour l'URL.
   */
  importWebViewCookies: (url: string) => Promise<string[]>
  /** Supprime tous les cookies (fetch et WebView, donc aussi la session CAS de l'ENT). */
  clearAll: () => Promise<void>
}

export default requireOptionalNativeModule<EvalioCookiesNativeModule>('EvalioCookies')
