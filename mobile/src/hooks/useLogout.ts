import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRouter } from 'expo-router'
import { useServices } from '@/services/services'
import { useSessionNotice } from '@/services/session'

/**
 * `POST /api/auth/logout` (204), puis suppression des cookies (API et WebView : la session ENT stockée dans
 * la WebView disparaît aussi), cache vidé et retour à la connexion. Même en cas d'échec réseau, l'appareil
 * est nettoyé : on ne laisse jamais de notes affichées.
 */
export function useLogout() {
  const { api, cookies } = useServices()
  const queryClient = useQueryClient()
  const router = useRouter()
  const { setNotice } = useSessionNotice()

  async function cleanUp() {
    await cookies?.clear()
    queryClient.removeQueries()
    setNotice('logout')
    router.replace('/connexion')
  }

  return useMutation({
    mutationFn: () => api.logout(),
    onSettled: () => cleanUp(),
  })
}
