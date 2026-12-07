import Svg, { Path } from 'react-native-svg'

/** Icônes des maquettes (traits 1,7 px, extrémités arrondies), redessinées en 24 × 24. */
const paths = {
  accueil: [
    'M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Z',
    'M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Z',
    'M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1Z',
    'M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1Z',
  ],
  notes: ['M8 3h8l4 4v14H4V3h4Z', 'M8 11h8M8 15h6M15 3v5h5'],
  ue: ['M12 3l10 5-10 5L2 8l10-5Z', 'M4 12l8 4 8-4M4 16l8 4 8-4'],
  profil: ['M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z', 'M4 21a8 8 0 0 1 16 0'],
  cloche: ['M10 21h4M6 8a6 6 0 1 1 12 0c0 7 3 7 3 9H3c0-2 3-2 3-9Z'],
  chevronBas: ['M7 10l5 5 5-5'],
  chevronHaut: ['M7 14l5-5 5 5'],
  chevronDroite: ['M10 7l5 5-5 5'],
  chevronGauche: ['M15 6l-6 6 6 6'],
  fermer: ['M6 6l12 12M18 6L6 18'],
  coche: ['M5 12.5l4.5 4.5L19 7.5'],
  fleche: ['M5 12h14M13 6l6 6-6 6'],
} as const

export type IconName = keyof typeof paths

export function Icon({
  name,
  size = 24,
  color,
  strokeWidth = 1.9,
}: {
  name: IconName
  size?: number
  color: string
  strokeWidth?: number
}) {
  return (
    <Svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      accessibilityElementsHidden
      importantForAccessibility="no-hide-descendants"
    >
      {paths[name].map((d) => (
        <Path
          key={d}
          d={d}
          stroke={color}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      ))}
    </Svg>
  )
}
