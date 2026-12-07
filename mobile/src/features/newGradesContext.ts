import { createContext, useContext } from 'react'

export interface NewGradesContextValue {
  /** Des notes nouvelles n'ont pas encore été vues : point bleu sur la cloche. */
  hasUnseen: boolean
  /** Ouvre la feuille « Nouvelle note » (cloche). */
  openNewGrades: () => void
}

export const NewGradesContext = createContext<NewGradesContextValue>({
  hasUnseen: false,
  openNewGrades: () => undefined,
})

export function useNewGradesSheet(): NewGradesContextValue {
  return useContext(NewGradesContext)
}
