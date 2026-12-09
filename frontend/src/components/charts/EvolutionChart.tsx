import {
  CartesianGrid,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  capitalize,
  type EvolutionPoint,
  formatDayMonth,
  formatGrade,
  formatMonth,
  VALIDATION_THRESHOLD,
} from '@evalio/shared'

interface EvolutionChartProps {
  points: EvolutionPoint[]
}

/** Axe vertical : pas de 2, englobe les points et le seuil de 10 (Figma : 10 → 16). */
function yDomain(points: EvolutionPoint[]): [number, number] {
  const values = points.map((point) => point.average)
  const min = Math.min(VALIDATION_THRESHOLD, ...values)
  const max = Math.max(VALIDATION_THRESHOLD + 2, ...values)
  const low = Math.max(0, Math.floor(min / 2) * 2)
  const high = Math.min(20, Math.max(low + 6, Math.ceil(max / 2) * 2))
  return [low, high]
}

function ticks([low, high]: [number, number]): number[] {
  const result: number[] = []
  for (let value = low; value <= high; value += 2) result.push(value)
  return result
}

/** Libellés de mois sous le graphique : premier, milieu, dernier (Figma : Septembre … Novembre). */
function monthLabels(points: EvolutionPoint[]): string[] {
  const months = [...new Set(points.map((point) => capitalize(formatMonth(point.date))))]
  if (months.length <= 3) return months
  return [months[0], months[Math.floor((months.length - 1) / 2)], months[months.length - 1]]
}

/** Graphique « Évolution de la moyenne » ; un tableau masqué donne les mêmes valeurs aux lecteurs d'écran. */
export function EvolutionChart({ points }: EvolutionChartProps) {
  const data = points.map((point) => ({ ...point, label: formatDayMonth(point.date) }))
  const domain = yDomain(points)
  const first = points[0]
  const last = points[points.length - 1]
  const summary =
    first && last
      ? `Moyenne passée de ${formatGrade(first.average)} le ${formatDayMonth(first.date)} à ${formatGrade(last.average)} le ${formatDayMonth(last.date)}. Seuil de validation : 10.`
      : ''

  return (
    <figure className="flex flex-col gap-3">
      <div className="h-[170px] w-full" role="img" aria-label={summary}>
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ top: 8, right: 8, left: -18, bottom: 0 }}>
            <CartesianGrid stroke="var(--line)" vertical={false} />
            <XAxis dataKey="label" hide />
            <YAxis
              domain={domain}
              ticks={ticks(domain)}
              tick={{ fill: 'var(--muted)', fontSize: 10 }}
              axisLine={false}
              tickLine={false}
            />
            <Tooltip
              formatter={(value) => [formatGrade(Number(value)), 'Moyenne']}
              labelFormatter={(label) => String(label)}
              contentStyle={{
                borderRadius: 8,
                border: '1px solid var(--line)',
                background: 'var(--surface)',
                color: 'var(--ink)',
                fontSize: 12,
              }}
            />
            <ReferenceLine y={VALIDATION_THRESHOLD} stroke="var(--muted)" strokeDasharray="4 4" />
            <Line
              type="linear"
              dataKey="average"
              stroke="var(--brand)"
              strokeWidth={2}
              dot={{ r: 3, fill: 'var(--surface)', stroke: 'var(--brand)', strokeWidth: 2 }}
              activeDot={{ r: 4 }}
              isAnimationActive={false}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <div
        className="flex w-full items-start justify-between text-[10px] leading-[15px] text-muted"
        aria-hidden="true"
      >
        {monthLabels(points).map((month) => (
          <span key={month}>{month}</span>
        ))}
      </div>
      <table className="sr-only">
        <caption>Évolution de la moyenne indicative du semestre</caption>
        <thead>
          <tr>
            <th scope="col">Date</th>
            <th scope="col">Moyenne</th>
          </tr>
        </thead>
        <tbody>
          {points.map((point) => (
            <tr key={point.date}>
              <td>{formatDayMonth(point.date)}</td>
              <td>{formatGrade(point.average)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="h-px w-full bg-line" aria-hidden="true" />
      <figcaption className="flex flex-wrap gap-x-4 gap-y-1 text-[11px] leading-4 text-muted">
        <span className="inline-flex items-center gap-1.5">
          <span aria-hidden="true" className="inline-block h-0.5 w-3 bg-brand" />
          Votre moyenne
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span
            aria-hidden="true"
            className="inline-block w-3 border-t-2 border-dashed border-muted"
          />
          Seuil de validation
        </span>
      </figcaption>
    </figure>
  )
}
