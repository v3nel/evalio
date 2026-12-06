import { type KeyboardEvent, useEffect, useId, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import type { SearchHit } from '@evalio/shared'
import { Icon } from '@/components/Icon.tsx'
import { useSearch } from '@/hooks/useGrades.ts'
import { cn } from '@/lib/utils.ts'

const KIND_LABEL: Record<SearchHit['kind'], string> = {
  ue: 'UE',
  ressource: 'Ressource',
  sae: 'SAÉ',
}

function hitPath(hit: SearchHit): string {
  const id = encodeURIComponent(hit.id)
  return hit.kind === 'ue' ? `/ue/${id}` : `/ressources/${id}`
}

function useDebounced(value: string, delay: number): string {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay)
    return () => window.clearTimeout(timer)
  }, [value, delay])
  return debounced
}

interface SearchBoxProps {
  semesterId: string
  className?: string
  autoFocus?: boolean
  onDone?: () => void
}

/** Recherche (Figma « Rechercher une ressource… ») : combobox ARIA, navigation au clavier. */
export function SearchBox({ semesterId, className, autoFocus, onDone }: SearchBoxProps) {
  const navigate = useNavigate()
  const listId = useId()
  const [query, setQuery] = useState('')
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(-1)
  const rootRef = useRef<HTMLDivElement>(null)
  const term = useDebounced(query, 200)
  const search = useSearch(term, semesterId)
  const hits = search.data ?? []
  const showList = open && query.trim().length >= 2

  useEffect(() => {
    function handleClick(event: MouseEvent) {
      if (!rootRef.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', handleClick)
    return () => document.removeEventListener('mousedown', handleClick)
  }, [])

  function go(hit: SearchHit) {
    setOpen(false)
    setQuery('')
    setActive(-1)
    onDone?.()
    navigate(hitPath(hit))
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      setOpen(true)
      setActive((index) => (hits.length ? (index + 1) % hits.length : -1))
    } else if (event.key === 'ArrowUp') {
      event.preventDefault()
      setActive((index) => (hits.length ? (index <= 0 ? hits.length - 1 : index - 1) : -1))
    } else if (event.key === 'Enter') {
      const hit = hits[active] ?? (hits.length === 1 ? hits[0] : undefined)
      if (hit) {
        event.preventDefault()
        go(hit)
      }
    } else if (event.key === 'Escape') {
      setOpen(false)
      setActive(-1)
    }
  }

  const optionId = (index: number) => `${listId}-option-${index}`

  return (
    <div ref={rootRef} className={cn('relative', className)}>
      <div className="flex h-9 w-full items-center gap-2 rounded-lg bg-canvas px-2 focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-brand">
        <Icon name="search" size={16} className="text-muted" />
        <input
          type="search"
          role="combobox"
          aria-label="Rechercher une ressource, une SAÉ ou une UE"
          aria-autocomplete="list"
          aria-expanded={showList}
          aria-controls={listId}
          aria-activedescendant={showList && active >= 0 ? optionId(active) : undefined}
          autoFocus={autoFocus}
          value={query}
          onChange={(event) => {
            setQuery(event.target.value)
            setOpen(true)
            setActive(-1)
          }}
          onFocus={() => setOpen(true)}
          onKeyDown={handleKeyDown}
          placeholder="Rechercher une ressource…"
          className="w-full bg-transparent text-xs leading-[17px] text-ink placeholder:text-muted focus-visible:outline-none [&::-webkit-search-cancel-button]:hidden"
        />
      </div>
      {showList ? (
        <div className="absolute right-0 z-30 mt-2 w-full min-w-72 overflow-hidden rounded-lg border border-line bg-surface shadow-md">
          <ul id={listId} role="listbox" aria-label="Résultats de recherche">
            {hits.map((hit, index) => (
              <li
                key={`${hit.kind}-${hit.id}`}
                id={optionId(index)}
                role="option"
                aria-selected={index === active}
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => go(hit)}
                onMouseEnter={() => setActive(index)}
                className={cn(
                  'flex cursor-pointer items-center gap-2 px-3 py-2',
                  index === active ? 'bg-canvas' : 'bg-surface',
                )}
              >
                <span className="w-16 shrink-0 text-[11px] font-medium text-muted">{hit.code}</span>
                <span className="min-w-0 flex-1 truncate text-xs text-ink">{hit.title}</span>
                <span className="text-[10px] text-muted">{KIND_LABEL[hit.kind]}</span>
              </li>
            ))}
          </ul>
          <p className="px-3 py-2 text-xs text-muted" aria-live="polite">
            {search.isFetching
              ? 'Recherche…'
              : search.isError
                ? 'La recherche a échoué.'
                : hits.length === 0 && term.trim().length >= 2
                  ? 'Aucun résultat'
                  : hits.length > 0
                    ? `${hits.length} résultat${hits.length > 1 ? 's' : ''}`
                    : ''}
          </p>
        </div>
      ) : null}
    </div>
  )
}
