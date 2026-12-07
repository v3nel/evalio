import { type ReactNode, useEffect, useState } from 'react'
import { AppState, Platform } from 'react-native'
import { focusManager, QueryClientProvider, useQueryClient } from '@tanstack/react-query'
import { useRouter } from 'expo-router'
import { SafeAreaProvider } from 'react-native-safe-area-context'
import { isUnauthorized, queryKeys } from '@evalio/shared'
import { createQueryClient } from '@/services/queryClient'
import { type AppServices, getDefaultServices, ServicesContext } from '@/services/services'
import { SessionNoticeProvider, useSessionNotice } from '@/services/session'
import { ThemeProvider } from '@/theme/ThemeProvider'

/** Rafraîchit les données quand l'app revient au premier plan (équivalent du focus fenêtre du web). */
function useAppStateFocus() {
  useEffect(() => {
    if (Platform.OS === 'web') return
    focusManager.setEventListener((handleFocus) => {
      const subscription = AppState.addEventListener('change', (state) => {
        handleFocus(state === 'active')
      })
      return () => subscription.remove()
    })
  }, [])
}

/**
 * Toute réponse 401 après une connexion réussie (inactivité de 30 min, durée max de 8 h, session ouverte
 * ailleurs) : cache vidé, retour à la connexion avec « Votre session a expiré ».
 */
function AuthWatcher() {
  const queryClient = useQueryClient()
  const router = useRouter()
  const { setNotice } = useSessionNotice()

  useEffect(() => {
    function handle(error: unknown) {
      if (!isUnauthorized(error)) return
      // Premier lancement sans session : le layout des onglets redirige déjà, sans parler d'expiration.
      if (queryClient.getQueryData(queryKeys.me) === undefined) return
      queryClient.removeQueries()
      setNotice('expired')
      router.replace('/connexion')
    }
    const unsubscribeQueries = queryClient.getQueryCache().subscribe((event) => {
      if (event.type === 'updated' && event.action.type === 'error') handle(event.action.error)
    })
    const unsubscribeMutations = queryClient.getMutationCache().subscribe((event) => {
      if (event.type === 'updated' && event.action.type === 'error') handle(event.action.error)
    })
    return () => {
      unsubscribeQueries()
      unsubscribeMutations()
    }
  }, [queryClient, router, setNotice])

  return null
}

export function AppProviders({
  children,
  services: injected,
}: {
  children: ReactNode
  services?: AppServices
}) {
  const [services] = useState(() => injected ?? getDefaultServices())
  const [queryClient] = useState(createQueryClient)
  useAppStateFocus()
  return (
    <SafeAreaProvider>
      <ServicesContext.Provider value={services}>
        <QueryClientProvider client={queryClient}>
          <SessionNoticeProvider>
            <ThemeProvider>
              <AuthWatcher />
              {children}
            </ThemeProvider>
          </SessionNoticeProvider>
        </QueryClientProvider>
      </ServicesContext.Provider>
    </SafeAreaProvider>
  )
}
