import { useRef, useState } from 'react'
import { ActivityIndicator, Pressable, StyleSheet, View } from 'react-native'
import { useQueryClient } from '@tanstack/react-query'
import { useRouter } from 'expo-router'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { WebView, type WebViewNavigation } from 'react-native-webview'
import { AppText } from '@/components/AppText'
import { Icon } from '@/components/Icon'
import { Button } from '@/components/ui'
import { classifyCasNavigation, mobileCasLoginUrl } from '@/services/casFlow'
import { useServices } from '@/services/services'
import { useSessionNotice } from '@/services/session'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, space } from '@/theme/tokens'

/**
 * Connexion CAS dans une WebView de l'app (et non le navigateur système) : le cookie de session
 * `EVALIO_SESSION` posé à la fin du CAS reste dans un magasin que `fetch` peut utiliser (voir
 * `services/cookies.ts`). La WebView ne lit jamais le mot de passe : la saisie se fait sur la page du CAS.
 */
export default function ConnexionEntScreen() {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  const router = useRouter()
  const queryClient = useQueryClient()
  const { baseUrl, cookies } = useServices()
  const { setNotice } = useSessionNotice()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const done = useRef(false)

  function close() {
    if (router.canGoBack()) router.back()
    else router.replace('/connexion')
  }

  async function finish() {
    if (done.current) return
    done.current = true
    const ok = (await cookies?.importFromWebView().catch(() => false)) ?? false
    if (!ok) {
      setError(
        'La session n’a pas pu être récupérée sur cet appareil. Utilisez un build de développement Evalio (le module de cookies natif est absent d’Expo Go).',
      )
      return
    }
    queryClient.removeQueries()
    setNotice(null)
    router.dismissAll()
    router.replace('/')
  }

  function fail() {
    if (done.current) return
    done.current = true
    setNotice('cas-error')
    close()
  }

  /** Intercepte le retour sur l'origine de l'API avant de charger la page (inutile dans l'app). */
  function onShouldStart(request: { url: string }): boolean {
    const outcome = classifyCasNavigation(request.url, baseUrl)
    if (outcome === 'success') {
      void finish()
      return false
    }
    if (outcome === 'failure') {
      fail()
      return false
    }
    return true
  }

  function onNavigation(state: WebViewNavigation) {
    // Filet de sécurité : certaines redirections serveur ne passent pas par onShouldStartLoadWithRequest.
    const outcome = classifyCasNavigation(state.url, baseUrl)
    if (outcome === 'success') void finish()
    else if (outcome === 'failure') fail()
  }

  return (
    <View style={[styles.root, { backgroundColor: colors.bg, paddingTop: insets.top }]}>
      <View style={[styles.bar, { borderBottomColor: colors.border }]}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Annuler la connexion"
          onPress={close}
          style={styles.close}
        >
          <Icon name="fermer" color={colors.text} />
        </Pressable>
        <AppText variant="bodyStrong" accessibilityRole="header" style={styles.title}>
          Connexion ENT
        </AppText>
        <View style={styles.close}>
          {loading ? (
            <ActivityIndicator color={colors.primary} accessibilityLabel="Chargement" />
          ) : null}
        </View>
      </View>
      {error ? (
        <View style={styles.error} accessibilityRole="alert">
          <AppText variant="body">{error}</AppText>
          <Button label="Retour" variant="secondary" onPress={close} />
        </View>
      ) : (
        <WebView
          source={{ uri: mobileCasLoginUrl(baseUrl) }}
          onShouldStartLoadWithRequest={onShouldStart}
          onNavigationStateChange={onNavigation}
          onLoadStart={() => setLoading(true)}
          onLoadEnd={() => setLoading(false)}
          onError={() =>
            setError(
              'Impossible de joindre le service de connexion. Vérifiez votre connexion internet.',
            )
          }
          sharedCookiesEnabled
          thirdPartyCookiesEnabled
          incognito={false}
          cacheEnabled={false}
          setSupportMultipleWindows={false}
          originWhitelist={['https://*', 'http://*', 'evalio://*']}
          style={{ backgroundColor: colors.bg }}
        />
      )}
    </View>
  )
}

const styles = StyleSheet.create({
  root: { flex: 1 },
  bar: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: space.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
  },
  close: { width: HIT_TARGET, height: HIT_TARGET, alignItems: 'center', justifyContent: 'center' },
  title: { flex: 1, textAlign: 'center' },
  error: { padding: space.xl, gap: space.lg },
})
