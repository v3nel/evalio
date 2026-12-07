import { Pressable, StyleSheet, View } from 'react-native'
import {
  displayedScore,
  evaluationStatusKind,
  type Evaluation,
  formatDayMonth,
  formatGrade,
  formatGradeShort,
  type ModuleSummary,
  progressTowardThreshold,
  type RecentGrade,
  STATUS_LABELS,
  type UeSummary,
  gradeTone,
} from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { gradeA11yLabel, ScorePill, StatusChip } from '@/components/grades'
import { Icon } from '@/components/Icon'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space, toneColors } from '@/theme/tokens'

/** Carte UE du carrousel « Mes UE » (code, moyenne colorée, barre vers 10/20, statut). */
export function UeCard({
  ue,
  onPress,
  width = 148,
}: {
  ue: UeSummary
  onPress: () => void
  width?: number
}) {
  const { colors } = useTheme()
  const tone = toneColors(colors, gradeTone(ue.average))
  const status = STATUS_LABELS[ue.status]
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${ue.code}, ${ue.title}. Moyenne ${gradeA11yLabel(ue.average)}. ${status}`}
      accessibilityHint="Ouvre le détail de l’UE"
      onPress={onPress}
      testID={`ue-card-${ue.id}`}
      style={({ pressed }) => [
        styles.ueCard,
        { width, borderColor: colors.border, backgroundColor: colors.bg },
        pressed && { opacity: 0.75 },
      ]}
    >
      <AppText variant="label">{ue.code}</AppText>
      <View style={styles.ueAverage}>
        <AppText
          variant="heading"
          maxFontSizeMultiplier={1.4}
          style={{
            color: ue.average == null ? colors.textMuted : tone.fg,
            fontSize: 26,
            lineHeight: 32,
          }}
        >
          {formatGrade(ue.average)}
        </AppText>
        <AppText variant="small" tone="muted">
          /20
        </AppText>
      </View>
      <View style={[styles.track, { backgroundColor: colors.surface }]}>
        <View
          testID={`ue-progress-${ue.id}`}
          style={[
            styles.bar,
            { width: `${progressTowardThreshold(ue.average)}%`, backgroundColor: tone.fg },
          ]}
        />
      </View>
      <StatusChip kind={ue.status} />
    </Pressable>
  )
}

/** Ligne « Dernières notes » : module, type · évaluation, date, badge « Nouveau », note. */
export function RecentGradeRow({ grade, onPress }: { grade: RecentGrade; onPress: () => void }) {
  const score = displayedScore(grade.grade)
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${grade.moduleCode} ${grade.moduleTitle}, ${grade.type} ${grade.evaluationTitle}, ${formatDayMonth(grade.date)}${grade.isNew ? ', nouvelle note' : ''}. ${gradeA11yLabel(score, grade.grade.status)}`}
      onPress={onPress}
      style={({ pressed }) => [styles.row, pressed && { opacity: 0.7 }]}
    >
      <View style={styles.rowText}>
        <AppText variant="label">
          {grade.moduleCode} · {grade.moduleTitle}
        </AppText>
        <AppText variant="caption" tone="muted">
          {grade.type} · {grade.evaluationTitle}
        </AppText>
        <View style={styles.inline}>
          <AppText variant="caption" tone="muted">
            {formatDayMonth(grade.date)}
          </AppText>
          {grade.isNew ? <StatusChip kind="nouveau" /> : null}
        </View>
      </View>
      <ScorePill score={score} status={grade.grade.status} />
    </Pressable>
  )
}

/** Ligne « Ressources et SAÉs » du détail d'UE. */
export function ModuleRow({
  module,
  coefficient,
  onPress,
}: {
  module: ModuleSummary
  coefficient: number
  onPress: () => void
}) {
  const { colors } = useTheme()
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${module.title}, ${module.code}, coefficient ${formatGradeShort(coefficient)}. Moyenne ${gradeA11yLabel(module.average)}`}
      onPress={onPress}
      testID={`module-row-${module.id}`}
      style={({ pressed }) => [styles.row, pressed && { opacity: 0.7 }]}
    >
      <View style={styles.rowText}>
        <AppText variant="body">{module.title}</AppText>
        <AppText variant="small" tone="muted">
          {module.code} · Coef. {formatGradeShort(coefficient)}
        </AppText>
      </View>
      <ScorePill score={module.average} />
      <Icon name="chevronDroite" size={20} color={colors.textMuted} />
    </Pressable>
  )
}

/** Ligne d'évaluation du détail de ressource : note + statut (« Noté », « Absent »…). */
export function EvaluationRow({ evaluation }: { evaluation: Evaluation }) {
  const kind = evaluationStatusKind(evaluation)
  const score = displayedScore(evaluation.grade)
  const meta = `${evaluation.type} · ${formatDayMonth(evaluation.date)} · Coef. ${formatGradeShort(evaluation.coefficient)}`
  return (
    <View
      style={styles.row}
      accessible
      accessibilityLabel={`${evaluation.title}, ${meta}${evaluation.isNew ? ', nouvelle note' : ''}. ${gradeA11yLabel(score, evaluation.grade.status)}, ${STATUS_LABELS[kind]}`}
    >
      <View style={styles.rowText}>
        <AppText variant="body">{evaluation.title}</AppText>
        <AppText variant="small" tone="muted">
          {meta}
        </AppText>
        {evaluation.isNew ? <StatusChip kind="nouveau" /> : null}
      </View>
      <View style={styles.evaluationRight}>
        <ScorePill score={score} status={evaluation.grade.status} />
        <StatusChip kind={kind} />
      </View>
    </View>
  )
}

const styles = StyleSheet.create({
  ueCard: {
    borderWidth: 1,
    borderRadius: radius.lg,
    padding: space.lg,
    gap: space.md,
  },
  ueAverage: { flexDirection: 'row', alignItems: 'baseline', gap: 4 },
  track: { height: 4, borderRadius: 2, overflow: 'hidden' },
  bar: { height: 4, borderRadius: 2 },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.md,
    minHeight: HIT_TARGET,
    paddingVertical: space.lg,
  },
  rowText: { flex: 1, gap: 4 },
  inline: { flexDirection: 'row', alignItems: 'center', gap: space.sm, flexWrap: 'wrap' },
  evaluationRight: { alignItems: 'flex-end', gap: space.sm },
})
