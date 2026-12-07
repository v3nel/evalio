package fr.evalio.cookies

import android.webkit.CookieManager
import expo.modules.kotlin.Promise
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/**
 * Android : la WebView et `fetch` (OkHttp, `ForwardingCookieHandler`) partagent déjà
 * `android.webkit.CookieManager`. Le module sert à lire le jeton CSRF et à tout effacer à la déconnexion.
 * Les valeurs des cookies ne sont jamais journalisées.
 */
class EvalioCookiesModule : Module() {
  private fun parse(header: String?): Map<String, String> =
    (header ?: "")
      .split(";")
      .mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) null else part.substring(0, index).trim() to part.substring(index + 1).trim()
      }
      .toMap()

  override fun definition() = ModuleDefinition {
    Name("EvalioCookies")

    AsyncFunction("getCookies") { url: String ->
      parse(CookieManager.getInstance().getCookie(url))
    }

    AsyncFunction("importWebViewCookies") { url: String ->
      val manager = CookieManager.getInstance()
      manager.flush()
      parse(manager.getCookie(url)).keys.toList()
    }

    AsyncFunction("clearAll") { promise: Promise ->
      val manager = CookieManager.getInstance()
      manager.removeAllCookies {
        manager.flush()
        promise.resolve(null)
      }
    }.runOnQueue(Queues.MAIN)
  }
}
