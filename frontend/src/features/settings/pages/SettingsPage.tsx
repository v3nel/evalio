import type { ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, LogOut } from 'lucide-react'
import { isApiError, isNotFound, type UserSettings } from '@evalio/shared'
import { queryKeys, useApi } from '@/api/index.ts'
import { ErrorState } from '@/components/feedback/ErrorState.tsx'
import { ContentSkeleton } from '@/components/feedback/PageSkeleton.tsx'
import { Page, PageHeading } from '@/components/layout/Page.tsx'
import { Button } from '@/components/ui/button.tsx'
import { useLogout } from '@/hooks/useLogout.ts'
import { useSemester } from '@/hooks/useSemester.ts'
import { type ThemePreference, useTheme } from '@/lib/theme.ts'
import { cn } from '@/lib/utils.ts'

const THEMES: { value: ThemePreference; label: string }[] = [
  { value: 'light', label: 'Clair' },
  { value: 'dark', label: 'Sombre' },
  { value: 'system', label: 'Système' },
]

function saveFile(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.append(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function Card({ id, title, children }: { id: string; title: string; children: ReactNode }) {
  return (
    <section
      aria-labelledby={id}
      className="flex flex-col gap-4 rounded-lg border border-line bg-surface p-5 sm:p-6"
    >
      <h2 id={id} className="text-[17px] leading-[25px] font-semibold text-ink">
        {title}
      </h2>
      {children}
    </section>
  )
}

/** « Paramètres » : écran absent de Figma, déduit du design system. */
export default function SettingsPage() {
  const api = useApi()
  const { student } = useSemester()
  const { preference, setPreference } = useTheme()
  const queryClient = useQueryClient()
  const logout = useLogout()

  const settings = useQuery({ queryKey: queryKeys.settings, queryFn: () => api.getSettings() })
  const update = useMutation({
    mutationFn: (patch: Partial<UserSettings>) => api.updateSettings(patch),
    onSuccess: (data) => queryClient.setQueryData(queryKeys.settings, data),
  })
  const exportData = useMutation({
    mutationFn: () => api.exportData(),
    onSuccess: ({ blob, filename }) => saveFile(blob, filename),
  })

  if (settings.isPending) return <ContentSkeleton label="Chargement des paramètres…" />
  if (settings.isError) {
    return <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
  }

  function chooseTheme(value: ThemePreference) {
    setPreference(value)
    update.mutate({ theme: value })
  }

  const exportError = exportData.isError
    ? isNotFound(exportData.error)
      ? 'L’export n’est pas encore disponible.'
      : isApiError(exportData.error) && exportData.error.code === 'RATE_LIMITED'
        ? 'Trop d’exports récents : réessayez dans une heure.'
        : 'Le téléchargement a échoué. Réessayez.'
    : null

  return (
    <Page title="Paramètres">
      <PageHeading
        title="Paramètres"
        subtitle="Votre profil provient de l’ENT. Evalio n’affiche que vos propres notes."
      />

      <Card id="profil-title" title="Profil">
        <dl className="grid gap-4 text-sm md:grid-cols-2">
          {[
            ['Nom', `${student.firstName} ${student.lastName}`],
            ['Courriel', student.email],
            ['Numéro étudiant', student.nip],
            ['Formation', `${student.group} · ${student.formation}`],
            ['Établissement', student.campus],
          ].map(([term, value]) => (
            <div key={term} className="min-w-0">
              <dt className="text-xs text-muted">{term}</dt>
              <dd className="mt-1 font-medium break-words text-ink">{value}</dd>
            </div>
          ))}
        </dl>
      </Card>

      <Card id="affichage-title" title="Affichage">
        <p className="-mt-2 text-xs text-muted">
          Les maquettes sont claires ; le thème sombre est une option. « Système » suit le réglage
          de votre appareil.
        </p>
        <div role="group" aria-labelledby="affichage-title" className="flex flex-wrap gap-2">
          {THEMES.map((item) => (
            <button
              key={item.value}
              type="button"
              aria-pressed={preference === item.value}
              onClick={() => chooseTheme(item.value)}
              className={cn(
                'rounded-lg px-3 py-2 text-xs',
                preference === item.value
                  ? 'bg-nav font-semibold text-brand'
                  : 'bg-canvas font-medium text-muted hover:text-ink',
              )}
            >
              {item.label}
            </button>
          ))}
        </div>
      </Card>

      <Card id="notifications-title" title="Notifications">
        <label className="flex items-center gap-3 text-sm text-ink">
          <input
            type="checkbox"
            checked={settings.data.notifyOnNewGrade}
            disabled={update.isPending}
            onChange={(event) => update.mutate({ notifyOnNewGrade: event.target.checked })}
            className="size-4 accent-brand"
          />
          Me signaler les nouvelles notes publiées
        </label>
        {update.isError ? (
          <p role="alert" className="text-xs text-bad">
            L’enregistrement a échoué. Réessayez.
          </p>
        ) : null}
      </Card>

      <Card id="donnees-title" title="Mes données">
        <p className="-mt-2 text-xs text-muted">
          Téléchargez un fichier JSON avec toutes les données qu’Evalio détient sur vous (profil,
          inscriptions, notes, réglages).
        </p>
        <Button
          type="button"
          variant="outline"
          className="w-fit"
          onClick={() => exportData.mutate()}
          disabled={exportData.isPending}
        >
          <Download className="size-4" aria-hidden="true" />
          {exportData.isPending ? 'Préparation…' : 'Télécharger mes données'}
        </Button>
        {exportError ? (
          <p role="alert" className="text-xs text-bad">
            {exportError}
          </p>
        ) : null}
      </Card>

      <Card id="session-title" title="Session">
        <p className="-mt-2 text-xs text-muted">
          La déconnexion referme la session Evalio sur cet appareil.
        </p>
        <Button
          type="button"
          variant="outline"
          className="w-fit"
          onClick={() => logout.mutate()}
          disabled={logout.isPending}
        >
          <LogOut className="size-4" aria-hidden="true" />
          {logout.isPending ? 'Déconnexion…' : 'Se déconnecter'}
        </Button>
        {logout.isError ? (
          <p role="alert" className="text-xs text-bad">
            La déconnexion a échoué. Réessayez.
          </p>
        ) : null}
      </Card>
    </Page>
  )
}
