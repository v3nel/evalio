import { Link } from 'react-router'
import { formatGradeShort, type ModuleSummary } from '@evalio/shared'
import { Note } from '@/components/Note.tsx'

interface ModuleTableProps {
  modules: ModuleSummary[]
  caption: string
  /** Libellé de la colonne coefficient (« Coefficient » ou « Coef. UE »). */
  coefficientLabel?: string
}

/**
 * Tableau Ressource / SAÉ – Coefficient – Moyenne (Figma « Table row »). Vraie sémantique de tableau ; la
 * ligne entière est cliquable via un lien étiré sur le titre.
 */
export function ModuleTable({
  modules,
  caption,
  coefficientLabel = 'Coefficient',
}: ModuleTableProps) {
  return (
    <table className="w-full border-collapse text-left">
      <caption className="sr-only">{caption}</caption>
      <thead>
        <tr className="h-9 bg-canvas text-[10px] leading-[15px] font-semibold tracking-[0.4px] text-muted uppercase">
          <th scope="col" className="rounded-l-lg px-3 font-semibold sm:px-4">
            Ressource / SAÉ
          </th>
          <th scope="col" className="w-20 px-2 text-right font-semibold sm:w-28">
            {coefficientLabel}
          </th>
          <th scope="col" className="w-[72px] px-2 text-right font-semibold">
            Moyenne
          </th>
          <th scope="col" className="w-8 rounded-r-lg sm:w-10">
            <span className="sr-only">Détail</span>
          </th>
        </tr>
      </thead>
      <tbody>
        {modules.map((module) => (
          <tr
            key={module.id}
            className="relative h-16 border-b border-line bg-surface transition-colors last:border-b-0 hover:bg-canvas/60"
          >
            <th scope="row" className="px-3 py-2 font-normal sm:px-4">
              <span className="block text-[11px] leading-4 font-medium text-muted">
                {module.code}
              </span>
              <Link
                to={`/ressources/${encodeURIComponent(module.id)}`}
                className="block text-sm leading-5 font-medium text-ink after:absolute after:inset-0 after:content-['']"
              >
                {module.title}
              </Link>
            </th>
            <td className="px-2 text-right text-sm leading-5 text-ink tabular-nums">
              {formatGradeShort(module.coefficient)}
            </td>
            <td className="px-2 text-right">
              <Note value={module.average} />
            </td>
            <td
              className="pr-3 text-right text-lg leading-[26px] text-muted sm:pr-4"
              aria-hidden="true"
            >
              →
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
