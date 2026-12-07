import { createContext, type ReactNode, useContext, useMemo, useState } from 'react'

/** Raison du dernier retour à l'écran de connexion, affichée une fois sur celui-ci. */
export type SessionNotice = 'expired' | 'logout' | 'cas-error' | null

interface SessionNoticeValue {
  notice: SessionNotice
  setNotice: (notice: SessionNotice) => void
}

const SessionNoticeContext = createContext<SessionNoticeValue | undefined>(undefined)

export function SessionNoticeProvider({ children }: { children: ReactNode }) {
  const [notice, setNotice] = useState<SessionNotice>(null)
  const value = useMemo(() => ({ notice, setNotice }), [notice])
  return <SessionNoticeContext.Provider value={value}>{children}</SessionNoticeContext.Provider>
}

export function useSessionNotice(): SessionNoticeValue {
  const context = useContext(SessionNoticeContext)
  if (!context) throw new Error('useSessionNotice doit être utilisé dans AppProviders')
  return context
}
