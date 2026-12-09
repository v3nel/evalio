import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { usePageTitle } from '@/hooks/usePageTitle.ts'
import { cn } from '@/lib/utils.ts'

interface PageProps {
  title: string
  children: ReactNode
  className?: string
}

/** Conteneur de page : marges responsives (16 px mobile, 32 px desktop) et titre d'onglet. */
export function Page({ title, children, className }: PageProps) {
  usePageTitle(title)
  return (
    <div className={cn('flex flex-col gap-5 px-4 py-6 sm:px-8 sm:py-8', className)}>{children}</div>
  )
}

interface PageHeadingProps {
  title: string
  subtitle?: ReactNode
  aside?: ReactNode
}

export function PageHeading({ title, subtitle, aside }: PageHeadingProps) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-start">
      <div className="flex min-w-0 flex-col gap-1">
        <h1 className="text-2xl leading-9 font-semibold text-ink sm:text-[28px] sm:leading-[41px]">
          {title}
        </h1>
        {subtitle ? <p className="text-sm leading-5 text-muted">{subtitle}</p> : null}
      </div>
      {aside ? <div className="shrink-0 sm:ml-auto">{aside}</div> : null}
    </div>
  )
}

export function Breadcrumb({ items }: { items: { label: string; to?: string }[] }) {
  return (
    <nav aria-label="Fil d’Ariane">
      <ol className="flex flex-wrap items-center gap-2 text-xs leading-[17px] font-medium text-muted">
        {items.map((item, index) => (
          <li key={item.label} className="flex items-center gap-2">
            {index > 0 ? <span aria-hidden="true">/</span> : null}
            {item.to ? (
              <Link to={item.to} className="hover:text-ink">
                {item.label}
              </Link>
            ) : (
              <span aria-current="page">{item.label}</span>
            )}
          </li>
        ))}
      </ol>
    </nav>
  )
}

/** Bandeau de synthèse gris (Figma) : colonnes séparées par un filet, empilées sous 1024 px. */
export function SummaryBand({ children, label }: { children: ReactNode; label: string }) {
  return (
    <section
      aria-label={label}
      className="flex flex-col gap-5 rounded-lg border border-line bg-canvas p-5 sm:p-6 lg:min-h-[120px] lg:flex-row lg:items-center lg:gap-8"
    >
      {children}
    </section>
  )
}

export function BandDivider() {
  return <div aria-hidden="true" className="h-px w-full shrink-0 bg-line lg:h-20 lg:w-px" />
}
