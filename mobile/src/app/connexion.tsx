import { ScrollView, StyleSheet, View } from 'react-native'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRouter } from 'expo-router'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { AppText } from '@/components/AppText'
import { Button, Separator, TextLink } from '@/components/ui'
import { useServices } from '@/services/services'
import { type SessionNotice, useSessionNotice } from '@/services/session'
import { useTheme } from '@/theme/ThemeProvider'
import { radius, space } from '@/theme/tokens'

const NOTICES: Record<Exclude<SessionNotice, null>, { text: string; tone: 'info' | 'error' }> = {
  expired: { text: 'Votre session a expiré. Reconnectez-vous pour voir vos notes.', tone: 'info' },
  logout: { text: 'Vous êtes déconnecté·e.', tone: 'info' },
  'cas-error': {
    text: 'La connexion à l’ENT a échoué. Réessayez ou contactez le support de l’université.',
    tone: 'error',
  },
}

/** Écran de connexion (Figma mobile 01). Bouton bleu marine sur mobile (rouge UM sur le web). */
export default function ConnexionScreen() {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  const router = useRouter()
  const queryClient = useQueryClient()
  const { mode, api } = useServices()
  const { notice, setNotice } = useSessionNotice()

  // Mode mock : connexion immédiate, sans CAS.
  const mockLogin = useMutation({
    mutationFn: () => api.loginWithCas('/'),
    onSuccess: () => {
      queryClient.removeQueries()
      setNotice(null)
      router.replace('/')
    },
  })

  function login() {
    if (mode === 'mock') mockLogin.mutate()
    else router.push('/connexion-ent')
  }

  const banner = notice ? NOTICES[notice] : null

  return (
    <ScrollView
      style={{ backgroundColor: colors.bg }}
      contentContainerStyle={[
        styles.content,
        { paddingTop: insets.top + space.xxl, paddingBottom: insets.bottom + space.xl },
      ]}
    >
      <View style={styles.brand}>
        <AppText variant="logo" tone="primary" style={styles.logo} accessibilityRole="header">
          Evalio
        </AppText>
        <AppText variant="caption" tone="muted">
          IUT Montpellier-Sète
        </AppText>
      </View>

      <View style={styles.hero}>
        <AppText variant="hero" accessibilityRole="header">
          Votre parcours,{'\n'}en clair.
        </AppText>
        <AppText variant="body" tone="muted">
          Vos notes, vos UE et votre progression.{'\n'}Tout votre semestre au même endroit.
        </AppText>
      </View>

      <View style={styles.actions}>
        {banner ? (
          <View
            accessibilityRole="alert"
            accessibilityLiveRegion="polite"
            style={[
              styles.banner,
              {
                backgroundColor: banner.tone === 'error' ? colors.dangerSoft : colors.primarySoft,
              },
            ]}
          >
            <AppText variant="caption" tone={banner.tone === 'error' ? 'danger' : 'primary'}>
              {banner.text}
            </AppText>
          </View>
        ) : null}
        <Button
          label="Se connecter avec l’ENT"
          icon="fleche"
          onPress={login}
          loading={mockLogin.isPending}
          accessibilityHint="Ouvre la page de connexion de l’université (CAS)"
        />
        <AppText variant="caption" tone="muted">
          Utilisez vos identifiants universitaires.{'\n'}Vous serez redirigé vers le service CAS.
        </AppText>
        <Separator />
        <AppText variant="caption" tone="muted">
          Vos données restent personnelles. Evalio ne conserve jamais votre mot de passe ENT.
        </AppText>
        {mode === 'mock' ? (
          <AppText variant="small" tone="muted">
            Mode démonstration : données fictives, sans connexion à l’université.
          </AppText>
        ) : null}
      </View>

      <View style={styles.footer}>
        <AppText variant="small" tone="muted">
          BUT Informatique · Université de Montpellier
        </AppText>
        <TextLink label="Protection des données" onPress={() => router.push('/confidentialite')} />
      </View>
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  content: { flexGrow: 1, paddingHorizontal: space.xl, gap: space.xxl },
  brand: { gap: space.sm },
  logo: { fontSize: 28, lineHeight: 34 },
  hero: { gap: space.lg, marginTop: space.xxl * 1.5 },
  actions: { gap: space.lg, marginTop: space.xxl },
  banner: { padding: space.md, borderRadius: radius.md },
  footer: { marginTop: 'auto', gap: space.xs },
})
