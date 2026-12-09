import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { useApi } from '@/api/index.ts'
import { browser } from '@/lib/browser.ts'

/**
 * `POST /api/auth/logout` (204), cache vidé, puis :
 * - si le backend renvoie `X-Cas-Logout-Url` (CAS activé), navigation pleine page vers cette URL pour fermer
 *   aussi la session ENT (VEN-282) ;
 * - sinon retour sur `/connexion`.
 */
export function useLogout() {
  const api = useApi()
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: () => api.logout(),
    onSuccess: ({ casLogoutUrl }) => {
      queryClient.removeQueries()
      if (casLogoutUrl) {
        browser.assign(casLogoutUrl)
        return
      }
      navigate('/connexion', { replace: true, state: { reason: 'logout' } })
    },
  })
}
