import type { ReactNode } from 'react'
import { Modal, Pressable, ScrollView, StyleSheet, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { AppText } from '@/components/AppText'
import { Icon } from '@/components/Icon'
import { useTheme } from '@/theme/ThemeProvider'
import { HIT_TARGET, radius, space } from '@/theme/tokens'

/**
 * Feuille du bas des maquettes (« Nouvelle note », « Choisir un semestre ») : poignée, titre, croix de
 * fermeture, contenu défilant, action principale. `Modal` natif : focus piégé pour VoiceOver
 * (`accessibilityViewIsModal`), bouton retour Android et voile cliquable ferment la feuille.
 */
export function BottomSheet({
  visible,
  onClose,
  title,
  badge,
  footer,
  children,
  testID,
}: {
  visible: boolean
  onClose: () => void
  title: string
  badge?: ReactNode
  footer?: ReactNode
  children: ReactNode
  testID?: string
}) {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <Modal
      visible={visible}
      transparent
      animationType="slide"
      onRequestClose={onClose}
      statusBarTranslucent
      navigationBarTranslucent
    >
      <View style={styles.root}>
        <Pressable
          style={[StyleSheet.absoluteFill, { backgroundColor: colors.overlay }]}
          onPress={onClose}
          importantForAccessibility="no"
          accessibilityElementsHidden
        />
        <View
          testID={testID}
          accessibilityViewIsModal
          style={[
            styles.sheet,
            { backgroundColor: colors.bg, paddingBottom: Math.max(insets.bottom, space.xl) },
          ]}
        >
          <View style={[styles.handle, { backgroundColor: colors.border }]} />
          <View style={styles.top}>
            <View style={styles.flex}>
              {badge ?? (
                <AppText variant="sheetTitle" accessibilityRole="header">
                  {title}
                </AppText>
              )}
            </View>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Fermer la feuille"
              onPress={onClose}
              style={styles.close}
            >
              <Icon name="fermer" color={colors.textMuted} />
            </Pressable>
          </View>
          <ScrollView style={styles.scroll} contentContainerStyle={styles.body}>
            {badge ? (
              <AppText variant="sheetTitle" accessibilityRole="header">
                {title}
              </AppText>
            ) : null}
            {children}
          </ScrollView>
          {footer ? <View style={styles.footer}>{footer}</View> : null}
        </View>
      </View>
    </Modal>
  )
}

const styles = StyleSheet.create({
  root: { flex: 1, justifyContent: 'flex-end' },
  flex: { flex: 1 },
  sheet: {
    borderTopLeftRadius: radius.xl,
    borderTopRightRadius: radius.xl,
    paddingHorizontal: space.xl,
    paddingTop: space.md,
    maxHeight: '88%',
  },
  handle: { alignSelf: 'center', width: 40, height: 4, borderRadius: 2, marginBottom: space.sm },
  top: { flexDirection: 'row', alignItems: 'center', minHeight: HIT_TARGET },
  close: {
    width: HIT_TARGET,
    height: HIT_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: -space.md,
  },
  scroll: { flexGrow: 0 },
  body: { gap: space.lg, paddingBottom: space.lg },
  footer: { paddingTop: space.sm },
})
