import { displayedScore, formatGrade, gradeTone, type GradeStatus } from '@evalio/shared'
import { cn } from '@/lib/utils.ts'

const toneClass = {
  good: 'bg-good-soft text-good',
  warn: 'bg-warn-soft text-warn',
  bad: 'bg-bad-soft text-bad',
  neutral: 'bg-transparent text-muted',
}

interface NoteProps {
  value: number | null
  status?: GradeStatus
  className?: string
}

/** Pastille de note (Figma « Note ») : vert ≥ 12, ambre 10–12, rouge < 10, tiret sans note. */
export function Note({ value, status = 'NOTE', className }: NoteProps) {
  const score = status === 'NOTE' ? value : displayedScore({ status, score: value })
  if (score == null) {
    return (
      <span className={cn('text-sm leading-5 text-muted', className)} data-tone="neutral">
        <span aria-hidden="true">—</span>
        <span className="sr-only">Pas de note</span>
      </span>
    )
  }

  const tone = gradeTone(score, status)
  return (
    <span
      data-tone={tone}
      className={cn(
        'inline-flex items-center rounded-lg px-2 py-1 text-sm leading-5 font-semibold tabular-nums',
        toneClass[tone],
        className,
      )}
    >
      {formatGrade(score)}
    </span>
  )
}
