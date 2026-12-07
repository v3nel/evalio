import { useCallback, useEffect, useMemo, useState } from 'react'
import { AppState } from 'react-native'
import * as Notifications from 'expo-notifications'
import { displayedScore, type Dashboard, formatGrade } from '@evalio/shared'
import type { NewGradeItem } from '@/components/sheets'
import { readItem, storageKeys, writeItem } from '@/services/storage'

const MAX_SEEN = 300

/**
 * Notes `isNew` (publiées depuis la connexion précédente, `previous_login_at` côté backend) du semestre
 * affiché et du semestre en cours, sans doublon.
 */
export function collectNewGrades(
  dashboards: (Dashboard | undefined)[],
  displayedSemesterId: string,
): NewGradeItem[] {
  const items: NewGradeItem[] = []
  const ids = new Set<string>()
  for (const dashboard of dashboards) {
    if (!dashboard) continue
    for (const grade of dashboard.recentGrades) {
      if (!grade.isNew || ids.has(grade.evaluationId)) continue
      ids.add(grade.evaluationId)
      items.push({
        grade,
        semester: dashboard.semester,
        otherSemester: dashboard.semester.id !== displayedSemesterId,
      })
    }
  }
  return items
}

/** Identifiants d'évaluations déjà signalées sur cet appareil (la feuille ne revient pas à chaque ouverture). */
export function useSeenGrades() {
  const [seen, setSeen] = useState<Set<string> | null>(null)

  useEffect(() => {
    let cancelled = false
    void readItem(storageKeys.seenGrades).then((raw) => {
      if (cancelled) return
      try {
        const parsed: unknown = raw ? JSON.parse(raw) : []
        setSeen(new Set(Array.isArray(parsed) ? parsed.map(String) : []))
      } catch {
        setSeen(new Set())
      }
    })
    return () => {
      cancelled = true
    }
  }, [])

  const markSeen = useCallback((ids: string[]) => {
    setSeen((current) => {
      const next = new Set(current ?? [])
      for (const id of ids) next.add(id)
      const list = [...next].slice(-MAX_SEEN)
      void writeItem(storageKeys.seenGrades, JSON.stringify(list))
      return new Set(list)
    })
  }, [])

  return { seen, markSeen }
}

/** Demande l'autorisation des notifications locales (opt-in « Me signaler les nouvelles notes »). */
export async function requestNotificationPermission(): Promise<boolean> {
  try {
    const current = await Notifications.getPermissionsAsync()
    if (current.granted) return true
    if (!current.canAskAgain) return false
    const asked = await Notifications.requestPermissionsAsync()
    return asked.granted
  } catch {
    return false
  }
}

/**
 * Notification locale pour des notes nouvelles détectées pendant que l'app n'est pas au premier plan.
 * Pas de serveur de push : rien n'est reçu quand l'app est fermée (push distant = suite, voir README).
 * Le texte ne contient que le module et la note, jamais d'identité.
 */
export async function notifyNewGrades(items: NewGradeItem[]): Promise<void> {
  if (items.length === 0) return
  const permission = await Notifications.getPermissionsAsync().catch(() => null)
  if (!permission?.granted) return
  const first = items[0].grade
  await Notifications.scheduleNotificationAsync({
    content: {
      title: items.length === 1 ? 'Nouvelle note' : `${items.length} nouvelles notes`,
      body:
        items.length === 1
          ? `${first.moduleCode} · ${first.evaluationTitle} : ${formatGrade(displayedScore(first.grade))}/20`
          : 'De nouvelles notes ont été publiées sur Evalio.',
    },
    trigger: null,
  })
}

/**
 * Nouvelles notes à signaler : feuille « Nouvelle note » au premier plan, notification locale (si activée
 * dans le profil) quand l'app est en arrière-plan au moment où elles arrivent.
 */
export function useNewGrades({
  dashboards,
  displayedSemesterId,
  notify,
}: {
  dashboards: (Dashboard | undefined)[]
  displayedSemesterId: string
  notify: boolean
}) {
  const { seen, markSeen } = useSeenGrades()
  const all = useMemo(
    () => collectNewGrades(dashboards, displayedSemesterId),
    [dashboards, displayedSemesterId],
  )
  const unseen = useMemo(
    () => (seen ? all.filter((item) => !seen.has(item.grade.evaluationId)) : []),
    [all, seen],
  )

  const unseenKey = unseen.map((item) => item.grade.evaluationId).join(',')
  useEffect(() => {
    if (!notify || unseen.length === 0 || AppState.currentState === 'active') return
    void notifyNewGrades(unseen)
    // Une seule notification par lot de notes.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [notify, unseenKey])

  return { all, unseen, ready: seen !== null, markSeen }
}
