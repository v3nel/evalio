import { Link } from 'react-router'
import { formatGrade, gradeTone, progressTowardThreshold, type UeSummary } from '@evalio/shared'
import { Statut } from '@/components/Statut.tsx'
import { cn } from '@/lib/utils.ts'

const scoreClass = {
  good: 'text-good',
  warn: 'text-warn',
  bad: 'text-bad',
  neutral: 'text-ink',
}

const barClass = {
  good: 'bg-good',
  warn: 'bg-warn',
  bad: 'bg-bad',
  neutral: 'bg-muted',
}

interface UeCardProps {
  ue: UeSummary
}

/** Carte d'UE du tableau de bord (Figma « UE card »). */
export function UeCard({ ue }: UeCardProps) {
  const tone = gradeTone(ue.average)
  const width = progressTowardThreshold(ue.average)

  return (
    <Link
      to={`/ue/${encodeURIComponent(ue.id)}`}
      className="group flex min-h-[216px] w-full min-w-0 flex-col gap-3 overflow-hidden rounded-lg border border-line bg-surface p-4 transition-colors hover:border-brand/40"
    >
      <p className="text-xs leading-[17px] font-semibold text-muted">{ue.code}</p>
      <p className="min-h-[57px] text-[13px] leading-[19px] font-medium text-ink group-hover:text-brand">
        {ue.title}
      </p>
      <p className="mt-auto flex items-baseline gap-1">
        <span
          data-tone={tone}
          className={cn('text-2xl leading-[35px] font-semibold tabular-nums', scoreClass[tone])}
        >
          {formatGrade(ue.average)}
        </span>
        <span className="text-xs leading-[17px] text-muted">/20</span>
      </p>
      <div className="h-1 w-full shrink-0 overflow-hidden rounded-lg bg-line" aria-hidden="true">
        <div className={cn('h-full rounded-lg', barClass[tone])} style={{ width: `${width}%` }} />
      </div>
      <Statut kind={ue.status} />
    </Link>
  )
}
