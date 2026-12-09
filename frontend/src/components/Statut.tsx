import { STATUS_LABELS, type StatusKind } from '@evalio/shared'
import { cn } from '@/lib/utils.ts'

const styles: Record<StatusKind, string> = {
  validee: 'bg-canvas text-muted',
  en_cours: 'bg-canvas text-muted',
  non_validee: 'bg-bad-soft text-bad',
  nouveau: 'bg-brand-soft text-brand',
  note: 'bg-canvas text-muted',
  absent: 'bg-canvas text-muted',
  abj: 'bg-canvas text-muted',
  attente: 'bg-canvas text-muted',
  dispense: 'bg-canvas text-muted',
  simulation: 'bg-brand-soft text-brand',
  count: 'bg-canvas text-muted',
}

interface StatutProps {
  kind: StatusKind
  label?: string
  className?: string
}

/** Badge de statut (Figma « Statut ») : le libellé porte toujours l'information, la couleur l'accompagne. */
export function Statut({ kind, label, className }: StatutProps) {
  return (
    <span
      data-kind={kind}
      className={cn(
        'inline-flex w-fit shrink-0 items-center rounded-lg px-2 py-1 text-[11px] leading-4 font-medium whitespace-nowrap',
        styles[kind],
        className,
      )}
    >
      {label ?? STATUS_LABELS[kind]}
    </span>
  )
}
