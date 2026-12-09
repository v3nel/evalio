import { Link, NavLink, useLocation } from 'react-router'
import type { StudentProfile } from '@evalio/shared'
import { Icon, type IconName } from '@/components/Icon.tsx'
import { Logo } from '@/components/Logo.tsx'
import { cn } from '@/lib/utils.ts'

/** Libellés de la maquette web (le mobile Figma dit « Notes », « UE », « Profil » : écart signalé). */
const NAV_LINKS: {
  to: string
  label: string
  icon: IconName
  match: (pathname: string) => boolean
}[] = [
  { to: '/', label: 'Tableau de bord', icon: 'dashboard', match: (path) => path === '/' },
  {
    to: '/notes',
    label: 'Mes notes',
    icon: 'notes',
    match: (path) => path === '/notes' || path.startsWith('/ressources/'),
  },
  {
    to: '/ue',
    label: 'UE',
    icon: 'ue',
    match: (path) => path === '/ue' || path.startsWith('/ue/'),
  },
  {
    to: '/semestres',
    label: 'Semestres',
    icon: 'semesters',
    match: (path) => path === '/semestres',
  },
  {
    to: '/parametres',
    label: 'Paramètres',
    icon: 'settings',
    match: (path) => path === '/parametres',
  },
]

interface SidebarProps {
  student: StudentProfile
  className?: string
  /** Appelé après un clic sur un lien (fermeture du tiroir mobile). */
  onNavigate?: () => void
}

/** Barre latérale web (Figma « Sidebar ») : logo, formation, navigation, étudiant connecté. */
export function Sidebar({ student, className, onNavigate }: SidebarProps) {
  const { pathname } = useLocation()

  return (
    <div className={cn('flex h-full w-56 shrink-0 flex-col gap-8 bg-canvas p-6', className)}>
      <div className="flex shrink-0 flex-col items-start gap-6">
        <Link to="/" aria-label="Evalio, tableau de bord" onClick={onNavigate}>
          <Logo />
        </Link>
        <p className="text-xs leading-[17px] font-medium text-muted">{student.formation}</p>
      </div>

      <nav aria-label="Navigation principale" className="min-h-0 flex-1 overflow-y-auto">
        <ul className="flex flex-col gap-2">
          {NAV_LINKS.map((link) => {
            const active = link.match(pathname)
            return (
              <li key={link.to}>
                <NavLink
                  to={link.to}
                  end={link.to === '/'}
                  onClick={onNavigate}
                  aria-current={active ? 'page' : undefined}
                  className={cn(
                    'flex h-11 items-center gap-3 rounded-lg p-3 text-[13px] leading-[19px] transition-colors',
                    active
                      ? 'bg-nav font-semibold text-brand'
                      : 'font-medium text-muted hover:bg-surface hover:text-ink',
                  )}
                >
                  <Icon name={link.icon} className={active ? 'text-brand' : 'text-muted'} />
                  {link.label}
                </NavLink>
              </li>
            )
          })}
        </ul>
      </nav>

      <div className="mt-auto flex shrink-0 flex-col gap-1">
        <p className="text-sm leading-5 font-semibold text-ink">
          {student.firstName} {student.lastName}
        </p>
        <p className="text-[11px] leading-4 text-muted">
          {student.group} · {student.formation}
        </p>
        <p className="text-[11px] leading-4 text-muted">{student.campus}</p>
      </div>
    </div>
  )
}
