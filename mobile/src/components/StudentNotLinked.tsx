import { StyleSheet, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { AppText } from '@/components/AppText'
import { Button } from '@/components/ui'
import { useLogout } from '@/hooks/useLogout'
import { useTheme } from '@/theme/ThemeProvider'
import { space } from '@/theme/tokens'

/** Compte ENT valide mais sans dossier ScoDoc rattaché (`STUDENT_NOT_FOUND`). Écran déduit (texte du web). */
export function StudentNotLinked() {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  const logout = useLogout()
  return (
    <View
      style={[styles.root, { backgroundColor: colors.bg, paddingTop: insets.top + space.xxl }]}
      accessibilityRole="alert"
    >
      <AppText variant="small" tone="muted" style={styles.overline}>
        COMPTE NON RATTACHÉ
      </AppText>
      <AppText variant="heading" accessibilityRole="header">
        Aucun dossier étudiant trouvé
      </AppText>
      <AppText variant="body" tone="muted">
        Votre connexion ENT a réussi, mais aucun dossier ScoDoc du BUT Informatique ne correspond à
        votre compte. Si vous êtes inscrit·e, contactez la scolarité de l’IUT.
      </AppText>
      <Button
        label={logout.isPending ? 'Déconnexion…' : 'Se déconnecter'}
        variant="secondary"
        loading={logout.isPending}
        onPress={() => logout.mutate()}
      />
    </View>
  )
}

const styles = StyleSheet.create({
  root: { flex: 1, paddingHorizontal: space.xl, gap: space.lg },
  overline: { letterSpacing: 1.2, fontFamily: 'Inter_600SemiBold' },
})
