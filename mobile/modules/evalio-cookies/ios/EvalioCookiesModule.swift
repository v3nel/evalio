import ExpoModulesCore
import WebKit

/// Pont entre `WKHTTPCookieStore` (WebView de connexion CAS) et `HTTPCookieStorage.shared` (utilisé par
/// `fetch` / NSURLSession de React Native). Les valeurs des cookies ne sont jamais journalisées.
public class EvalioCookiesModule: Module {
  public func definition() -> ModuleDefinition {
    Name("EvalioCookies")

    AsyncFunction("getCookies") { (url: URL) -> [String: String] in
      var result: [String: String] = [:]
      for cookie in HTTPCookieStorage.shared.cookies(for: url) ?? [] {
        result[cookie.name] = cookie.value
      }
      return result
    }

    AsyncFunction("importWebViewCookies") { (url: URL, promise: Promise) in
      let host = url.host ?? ""
      WKWebsiteDataStore.default().httpCookieStore.getAllCookies { cookies in
        var names: [String] = []
        for cookie in cookies where EvalioCookiesModule.matches(cookie: cookie, host: host) {
          HTTPCookieStorage.shared.setCookie(cookie)
          names.append(cookie.name)
        }
        promise.resolve(names)
      }
    }.runOnQueue(.main)

    AsyncFunction("clearAll") { (promise: Promise) in
      let storage = HTTPCookieStorage.shared
      for cookie in storage.cookies ?? [] {
        storage.deleteCookie(cookie)
      }
      WKWebsiteDataStore.default().removeData(
        ofTypes: [WKWebsiteDataTypeCookies, WKWebsiteDataTypeSessionStorage, WKWebsiteDataTypeLocalStorage],
        modifiedSince: Date.distantPast
      ) {
        promise.resolve(nil)
      }
    }.runOnQueue(.main)
  }

  static func matches(cookie: HTTPCookie, host: String) -> Bool {
    let domain = cookie.domain.hasPrefix(".") ? String(cookie.domain.dropFirst()) : cookie.domain
    return host == domain || host.hasSuffix("." + domain)
  }
}
