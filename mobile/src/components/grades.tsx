import { StyleSheet, View } from 'react-native'
import {
  formatGrade,
  type GradeStatus,
  gradeTone,
  gradeToneLabel,
  STATUS_LABELS,
  type StatusKind,
} from '@evalio/shared'
import { AppText, type TextVariant } from '@/components/AppText'
import { useTheme } from '@/theme/ThemeProvider'
import { radius, type ThemeColors, toneColors } from '@/theme/tokens'

/** Phrase lue par VoiceOver / TalkBack pour une note : la couleur n'est jamais la seule information. */
export function gradeA11yLabel(score: number | null, status?: GradeStatus): string {
  if (score == null) return 'Pas de note'
  const tone = gradeToneLabel(gradeTone(score, status))
  return `${formatGrade(score)} sur 20${tone ? `, ${tone}` : ''}`
}

/** Pastille de note colorée (vert ≥ 12, ambre 10 – 12, rouge < 10, « — » sans note). */
export function ScorePill({
  score,
  status,
  testID,
}: {
  score: number | null
  status?: GradeStatus
  testID?: string
}) {
  const { colors } = useTheme()
  const tone = gradeTone(score, status)
  const { fg, bg } = toneColors(colors, tone)
  return (
    <View
      testID={testID}
      accessible
      accessibilityLabel={gradeA11yLabel(score, status)}
      style={[styles.pill, { backgroundColor: bg }]}
    >
      <AppText variant="bodyStrong" style={[styles.pillText, { color: fg }]}>
        {score == null ? '—' : formatGrade(score)}
      </AppText>
    </View>
  )
}

function statusColors(c: ThemeColors, kind: StatusKind, colored: boolean) {
  if (kind === 'nouveau' || kind === 'simulation') return { fg: c.primary, bg: c.primarySoft }
  if (!colored) return { fg: c.textMuted, bg: c.surface }
  if (kind === 'validee') return { fg: c.success, bg: c.successSoft }
  if (kind === 'en_cours') return { fg: c.warning, bg: c.warningSoft }
  if (kind === 'non_validee') return { fg: c.danger, bg: c.dangerSoft }
  return { fg: c.textMuted, bg: c.surface }
}

/**
 * Puce de statut. Neutre (gris) dans les cartes UE et les évaluations comme sur Figma ; colorée pour le
 * badge du détail d'UE (« Non validée » rouge).
 */
export function StatusChip({
  kind,
  label,
  colored = false,
}: {
  kind: StatusKind
  label?: string
  colored?: boolean
}) {
  const { colors } = useTheme()
  const { fg, bg } = statusColors(colors, kind, colored)
  return (
    <View style={[styles.chip, { backgroundColor: bg }]}>
      <AppText variant="small" style={[styles.chipText, { color: fg }]}>
        {label ?? STATUS_LABELS[kind]}
      </AppText>
    </View>
  )
}

/** Grand chiffre « 12,37 /20 », coloré selon la note si `colored`. */
export function BigGrade({
  score,
  colored = true,
  variant = 'hero',
  size = 44,
}: {
  score: number | null
  colored?: boolean
  variant?: TextVariant
  size?: number
}) {
  const { colors } = useTheme()
  const color = colored ? toneColors(colors, gradeTone(score)).fg : colors.text
  return (
    <View
      style={styles.big}
      accessible
      accessibilityLabel={colored ? gradeA11yLabel(score) : `${formatGrade(score)} sur 20`}
    >
      <AppText
        variant={variant}
        maxFontSizeMultiplier={1.4}
        style={{
          color: score == null ? colors.textMuted : color,
          fontSize: size,
          lineHeight: size * 1.2,
        }}
      >
        {formatGrade(score)}
      </AppText>
      <AppText variant="caption" tone="muted" style={styles.suffix}>
        /20
      </AppText>
    </View>
  )
}

const styles = StyleSheet.create({
  pill: {
    minWidth: 60,
    paddingHorizontal: 10,
    paddingVertical: 5,
    borderRadius: radius.md,
    alignItems: 'center',
  },
  pillText: { fontVariant: ['tabular-nums'] },
  chip: {
    alignSelf: 'flex-start',
    paddingHorizontal: 8,
    paddingVertical: 4,
    borderRadius: radius.sm,
  },
  chipText: { fontFamily: 'Inter_500Medium' },
  big: { flexDirection: 'row', alignItems: 'baseline', flexWrap: 'wrap', gap: 6 },
  suffix: { fontSize: 15 },
})
