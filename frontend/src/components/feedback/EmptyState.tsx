import type { ReactNode } from 'react'
import { cn } from '@/lib/utils.ts'

interface EmptyStateProps {
  title: string
  children?: ReactNode
  action?: ReactNode
  className?: string
  /** `card` : bloc pleine largeur ; `inline` : texte discret dans une carte existante. */
  variant?: 'card' | 'inline'
}

/** État vide (hors maquette, même design system). */
export function EmptyState({
  title,
  children,
  action,
  className,
  variant = 'card',
}: EmptyStateProps) {
  if (variant === 'inline') {
    return (
      <div className={cn('flex flex-col gap-1 py-4', className)}>
        <p className="text-sm leading-5 font-medium text-ink">{title}</p>
        {children ? <p className="text-xs leading-[17px] text-muted">{children}</p> : null}
        {action}
      </div>
    )
  }
  return (
    <div
      className={cn(
        'flex flex-col items-center gap-2 rounded-lg border border-dashed border-line bg-canvas px-6 py-10 text-center',
        className,
      )}
    >
      <p className="text-[15px] leading-[22px] font-semibold text-ink">{title}</p>
      {children ? (
        <p className="max-w-md text-[13px] leading-[19px] text-muted">{children}</p>
      ) : null}
      {action}
    </div>
  )
}
