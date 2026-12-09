import { useEffect } from 'react'

/** Titre de l'onglet : « Page · Evalio » (annoncé par les lecteurs d'écran à chaque navigation). */
export function usePageTitle(title: string | undefined) {
  useEffect(() => {
    document.title = title ? `${title} · Evalio` : 'Evalio'
  }, [title])
}
