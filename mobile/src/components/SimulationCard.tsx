import { useState } from 'react'
import { LayoutAnimation, Pressable, StyleSheet, View } from 'react-native'
import {
  formatDayMonth,
  formatGrade,
  moduleKindLabel,
  requiredGradeForThreshold,
  simulationOutcome,
  type UeDetail,
  type UpcomingEvaluation,
  VALIDATION_THRESHOLD,
} from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { Icon } from '@/components/Icon'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

function upcomingMeta(upcoming: UpcomingEvaluation): string {
  const percent = Math.round(upcoming.weightInModule * 100)
  return `${formatDayMonth(upcoming.date)} · ${percent}\u00a0% de la ${moduleKindLabel(upcoming.moduleKind)}`
}

function Result({ ue, upcoming }: { ue: UeDetail; upcoming: UpcomingEvaluation }) {
  const { colors } = useTheme()
  const outcome = simulationOutcome(requiredGradeForThreshold(ue, upcoming))
  const intro = `Pour atteindre ${VALIDATION_THRESHOLD}/20 dans cette UE`
  let body: string
  let value: string | null = null
  switch (outcome.kind) {
    case 'possible':
      value = formatGrade(outcome.grade)
      body = `${intro} :`
      break
    case 'reached':
      body = `${intro}, n’importe quelle note suffit : le seuil est déjà assuré.`
      break
    case 'out_of_reach':
      body = `${intro}, il faudrait ${formatGrade(outcome.grade)}/20 : hors d’atteinte avec cette seule évaluation.`
      break
    default:
      body = 'Calcul impossible : la ressource n’a pas encore de moyenne.'
  }
  return (
    <View
      style={[styles.result, { backgroundColor: colors.primarySoft }]}
      accessible
      accessibilityLiveRegion="polite"
      accessibilityLabel={value ? `${body} ${value} sur 20` : body}
      testID="resultat-simulation"
    >
      <AppText variant="caption" tone="primary">
        {body}
      </AppText>
      {value ? (
        <AppText variant="heading" tone="primary" maxFontSizeMultiplier={1.4} style={styles.value}>
          {value} /20
        </AppText>
      ) : null}
    </View>
  )
}

/** Carte repliable « Quelle note me faut-il ? » (Figma 03 et composants). */
export function SimulationCard({ ue }: { ue: UeDetail }) {
  const { colors } = useTheme()
  const [open, setOpen] = useState(false)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const upcoming = ue.upcomingEvaluations
  const selected = upcoming.find((item) => item.id === selectedId) ?? upcoming[0]

  function toggle() {
    LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut)
    setOpen((value) => !value)
  }

  return (
    <View style={[styles.card, { borderColor: colors.border, backgroundColor: colors.bg }]}>
      <Pressable
        accessibilityRole="button"
        accessibilityState={{ expanded: open }}
        accessibilityLabel="Quelle note me faut-il ?"
        onPress={toggle}
        style={styles.header}
      >
        <AppText variant="bodyStrong" tone="primary" style={styles.flex}>
          Quelle note me faut-il ?
        </AppText>
        <Icon name={open ? 'chevronHaut' : 'chevronBas'} size={20} color={colors.primary} />
      </Pressable>
      {open ? (
        <View style={styles.content}>
          {upcoming.length === 0 || !selected ? (
            <AppText variant="caption" tone="muted">
              Aucune évaluation à venir n’est connue pour cette UE.
            </AppText>
          ) : (
            <>
              <View accessibilityRole="radiogroup" style={styles.options}>
                {upcoming.map((item) => {
                  const active = item.id === selected.id
                  return (
                    <Pressable
                      key={item.id}
                      accessibilityRole="radio"
                      accessibilityState={{ checked: active }}
                      accessibilityLabel={`${item.label}, ${upcomingMeta(item)}`}
                      onPress={() => setSelectedId(item.id)}
                      style={[
                        styles.option,
                        upcoming.length > 1 && {
                          borderColor: active ? colors.primary : colors.border,
                          borderWidth: 1,
                        },
                      ]}
                    >
                      <AppText variant="label">{item.label}</AppText>
                      <AppText variant="small" tone="muted">
                        {upcomingMeta(item)}
                      </AppText>
                    </Pressable>
                  )
                })}
              </View>
              <Result ue={ue} upcoming={selected} />
              <AppText variant="small" tone="muted">
                Les autres moyennes restent inchangées.
              </AppText>
            </>
          )}
        </View>
      ) : null}
    </View>
  )
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, borderRadius: radius.lg },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: 56,
    paddingHorizontal: space.lg,
  },
  flex: { flex: 1 },
  content: { gap: space.md, paddingHorizontal: space.lg, paddingBottom: space.lg },
  options: { gap: space.sm },
  option: {
    gap: 2,
    minHeight: HIT_TARGET,
    justifyContent: 'center',
    borderRadius: radius.md,
    padding: space.sm,
    marginHorizontal: -space.sm,
  },
  result: { gap: space.xs, padding: space.lg, borderRadius: radius.lg },
  value: { fontVariant: ['tabular-nums'] },
})
