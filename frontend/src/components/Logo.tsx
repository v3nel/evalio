import { cn } from '@/lib/utils.ts'

interface LogoProps {
  className?: string
}

/** Logotype Figma : « Evalio » en bleu primaire, graisse forte. */
export function Logo({ className }: LogoProps) {
  return (
    <span className={cn('text-[22px] leading-8 font-bold tracking-[-0.2px] text-brand', className)}>
      Evalio
    </span>
  )
}
