import { Pressable, StyleSheet, View } from 'react-native'
import {
  displayedScore,
  formatDayMonth,
  type RecentGrade,
  type Semester,
  semesterLongLabel,
  semesterTiming,
} from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { BottomSheet } from '@/components/BottomSheet'
import { BigGrade, StatusChip } from '@/components/grades'
import { Icon } from '@/components/Icon'
import { Button } from '@/components/ui'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

/** Feuille « Choisir un semestre » (Figma 06). */
export function SemesterSheet({
  visible,
  semesters,
  selectedId,
  onSelect,
  onClose,
}: {
  visible: boolean
  semesters: Semester[]
  selectedId: string
  onSelect: (id: string) => void
  onClose: () => void
}) {
  const { colors } = useTheme()
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Choisir un semestre"
      testID="feuille-semestre"
      footer={<Button label="Terminé" onPress={onClose} />}
    >
      <View accessibilityRole="radiogroup" style={styles.list}>
        {semesters.map((semester) => {
          const selected = semester.id === selectedId
          return (
            <Pressable
              key={semester.id}
              accessibilityRole="radio"
              accessibilityState={{ checked: selected }}
              accessibilityLabel={`${semesterLongLabel(semester)}, ${selected ? 'semestre affiché' : semesterTiming(semester)}`}
              onPress={() => onSelect(semester.id)}
              style={({ pressed }) => [
                styles.semester,
                { backgroundColor: selected ? colors.primarySoft : colors.surface },
                pressed && { opacity: 0.8 },
              ]}
            >
              <View style={styles.flex}>
                <AppText
                  variant="bodyStrong"
                  style={{ color: selected ? colors.primary : colors.textMuted }}
                >
                  {semesterLongLabel(semester)}
                </AppText>
                <AppText
                  variant="small"
                  style={{ color: selected ? colors.primary : colors.textMuted }}
                >
                  {selected ? 'Semestre affiché' : semesterTiming(semester)}
                </AppText>
              </View>
              {selected ? <Icon name="coche" size={20} color={colors.primary} /> : null}
            </Pressable>
          )
        })}
      </View>
    </BottomSheet>
  )
}

export interface NewGradeItem {
  grade: RecentGrade
  semester: Semester
  /** La note concerne un autre semestre que celui affiché sur l'accueil. */
  otherSemester: boolean
}

function NewGradeCard({ item }: { item: NewGradeItem }) {
  const { colors } = useTheme()
  const { grade } = item
  return (
    <View style={styles.newGrade}>
      <View style={[styles.gradeCard, { backgroundColor: colors.surface }]}>
        <View style={styles.flex}>
          <AppText variant="bodyStrong">{grade.evaluationTitle}</AppText>
          <AppText variant="small" tone="muted">
            {grade.type} · {formatDayMonth(grade.date)}
          </AppText>
        </View>
        <BigGrade score={displayedScore(grade.grade)} size={32} variant="heading" />
      </View>
      {item.otherSemester ? (
        <View style={styles.other}>
          <StatusChip kind="count" label={item.semester.label} />
          <AppText variant="caption" tone="muted">
            Cette note concerne un autre semestre que celui affiché sur votre accueil.
          </AppText>
        </View>
      ) : null}
    </View>
  )
}

/**
 * Feuille « Nouvelle note » (Figma 05), ouverte au lancement pour les notes `isNew` pas encore vues.
 * Plusieurs notes : titre au pluriel et une carte par note (déduit, Figma ne montre qu'une note).
 */
export function NewGradeSheet({
  visible,
  items,
  onClose,
}: {
  visible: boolean
  items: NewGradeItem[]
  onClose: () => void
}) {
  const first = items[0]
  const title =
    items.length === 0
      ? 'Aucune nouvelle note'
      : items.length === 1
        ? `Nouvelle note en ${first.grade.moduleCode} ${first.grade.moduleTitle}`
        : `${items.length} nouvelles notes`
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title={title}
      testID="feuille-nouvelle-note"
      badge={<StatusChip kind="nouveau" />}
      footer={<Button label="Fermer" onPress={onClose} />}
    >
      {items.length === 0 ? (
        <AppText variant="body" tone="muted">
          Vous êtes à jour : aucune note n’a été publiée depuis votre dernière connexion.
        </AppText>
      ) : null}
      {items.map((item) => (
        <View key={item.grade.evaluationId} style={styles.newGrade}>
          {items.length > 1 ? (
            <AppText variant="label">
              {item.grade.moduleCode} · {item.grade.moduleTitle}
            </AppText>
          ) : null}
          <NewGradeCard item={item} />
        </View>
      ))}
    </BottomSheet>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1, gap: 4 },
  list: { gap: space.md },
  semester: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.md,
    minHeight: HIT_TARGET,
    padding: space.lg,
    borderRadius: radius.lg,
  },
  newGrade: { gap: space.md },
  gradeCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.md,
    padding: space.lg,
    borderRadius: radius.lg,
  },
  other: { gap: space.sm },
})
