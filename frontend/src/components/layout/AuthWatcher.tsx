import { useEffect } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { isUnauthorized, queryKeys } from '@evalio/shared'

/**
 * Toute réponse 401 (session expirée, déconnexion dans un autre onglet) renvoie vers `/connexion`, en
 * vidant le cache pour ne laisser aucune note affichée.
 */
export function AuthWatcher() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const location = useLocation()
  const path = `${location.pathname}${location.search}`

  useEffect(() => {
    function handle(error: unknown) {
      if (!isUnauthorized(error) || location.pathname === '/connexion') return
      // Premier passage sans session : RequireAuth redirige déjà, sans parler d'expiration.
      if (queryClient.getQueryData(queryKeys.me) === undefined) return
      queryClient.removeQueries()
      navigate('/connexion', { replace: true, state: { from: path, reason: 'expired' } })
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
  }, [queryClient, navigate, location.pathname, path])

  return null
}
