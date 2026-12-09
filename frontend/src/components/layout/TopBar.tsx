import { useState } from 'react'
import { Link } from 'react-router'
import { Menu, Search, X } from 'lucide-react'
import type { Semester } from '@evalio/shared'
import { Icon } from '@/components/Icon.tsx'
import { SearchBox } from '@/components/layout/SearchBox.tsx'

interface TopBarProps {
  semesters: Semester[]
  semesterId: string
  onSemesterChange: (id: string) => void
  unreadCount: number
  onMenuClick: () => void
}

/** Barre supérieure (Figma « Top bar ») : semestre, recherche, notifications. */
export function TopBar({
  semesters,
  semesterId,
  onSemesterChange,
  unreadCount,
  onMenuClick,
}: TopBarProps) {
  const [searchOpen, setSearchOpen] = useState(false)

  return (
    <header className="sticky top-0 z-20 border-b border-line bg-surface lg:static lg:border-b-0">
      <div className="flex h-16 items-center gap-2 px-4 sm:gap-4 sm:px-8 lg:h-20">
        <button
          type="button"
          onClick={onMenuClick}
          className="-ml-2 flex size-10 items-center justify-center rounded-lg text-ink hover:bg-canvas lg:hidden"
          aria-label="Ouvrir le menu de navigation"
        >
          <Menu className="size-5" aria-hidden="true" />
        </button>

        {semesters.length > 0 ? (
          <div className="relative flex min-w-0 items-center">
            <label htmlFor="semester-select" className="sr-only">
              Semestre affiché
            </label>
            <select
              id="semester-select"
              value={semesterId}
              onChange={(event) => onSemesterChange(event.target.value)}
              className="h-10 max-w-[60vw] min-w-0 cursor-pointer appearance-none truncate rounded-lg bg-transparent py-2 pr-7 pl-1 text-sm leading-5 font-medium text-ink hover:bg-canvas sm:max-w-none"
            >
              {semesters.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.label} · {item.academicYear}
                </option>
              ))}
            </select>
            <Icon
              name="chevron"
              size={16}
              className="pointer-events-none absolute right-1.5 text-muted"
            />
          </div>
        ) : null}

        <div className="flex-1" />

        <SearchBox semesterId={semesterId} className="hidden w-72 md:block" />
        <button
          type="button"
          onClick={() => setSearchOpen((value) => !value)}
          aria-expanded={searchOpen}
          aria-controls="mobile-search"
          aria-label={searchOpen ? 'Fermer la recherche' : 'Rechercher'}
          className="flex size-10 items-center justify-center rounded-lg text-ink hover:bg-canvas md:hidden"
        >
          {searchOpen ? (
            <X className="size-5" aria-hidden="true" />
          ) : (
            <Search className="size-5" aria-hidden="true" />
          )}
        </button>

        <Link
          to="/notes"
          className="flex h-10 items-center gap-2 rounded-lg px-1 text-ink hover:bg-canvas"
          aria-label={
            unreadCount > 0
              ? `${unreadCount} nouvelle${unreadCount > 1 ? 's' : ''} note${unreadCount > 1 ? 's' : ''}`
              : 'Aucune nouvelle note'
          }
        >
          <Icon name="bell" size={20} />
          {unreadCount > 0 ? (
            <span
              aria-hidden="true"
              className="flex size-5 items-center justify-center rounded-md bg-brand text-[10px] leading-[15px] font-semibold text-white dark:text-surface"
            >
              {unreadCount}
            </span>
          ) : null}
        </Link>
      </div>
      {searchOpen ? (
        <div id="mobile-search" className="px-4 pb-3 md:hidden">
          <SearchBox semesterId={semesterId} autoFocus onDone={() => setSearchOpen(false)} />
        </div>
      ) : null}
    </header>
  )
}
