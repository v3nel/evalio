import { ScrollView, StyleSheet } from 'react-native'
import { useRouter } from 'expo-router'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { AppText } from '@/components/AppText'
import { TextLink } from '@/components/ui'
import { useTheme } from '@/theme/ThemeProvider'
import { space } from '@/theme/tokens'

const PARAGRAPHS = [
  'Les notes sont des données personnelles. Evalio n’affiche que les vôtres, à partir de la session ouverte via l’ENT (CAS).',
  'Les notes proviennent de ScoDoc. Une absence non justifiée compte comme 0/20 ; les absences justifiées et les évaluations en attente sont exclues du calcul. Les moyennes de promotion ne sont affichées qu’à partir de 5 étudiants.',
  'Depuis l’onglet Profil, vous pouvez exporter l’ensemble des données qu’Evalio détient sur vous (droit d’accès et de portabilité). Les données d’une année universitaire sont purgées le 20 août qui suit sa fin.',
  'Sur ce téléphone, Evalio ne garde que le cookie de session (dans le magasin du système), votre choix de thème et la liste des notes déjà signalées. Evalio ne conserve jamais votre mot de passe ENT.',
  'Projet étudiant non officiel, distinct des services de l’Université de Montpellier.',
]

/** « Protection des données » : écran déduit (texte repris du web). */
export default function ConfidentialiteScreen() {
  const { colors } = useTheme()
  const insets = useSafeAreaInsets()
  const router = useRouter()
  return (
    <ScrollView
      style={{ backgroundColor: colors.bg }}
      contentContainerStyle={[
        styles.content,
        { paddingTop: insets.top + space.lg, paddingBottom: insets.bottom + space.xl },
      ]}
    >
      <TextLink
        label="‹ Retour"
        accessibilityLabel="Retour"
        onPress={() => (router.canGoBack() ? router.back() : router.replace('/connexion'))}
      />
      <AppText variant="heading" accessibilityRole="header">
        Protection des données
      </AppText>
      {PARAGRAPHS.map((text) => (
        <AppText key={text} variant="body" tone="muted">
          {text}
        </AppText>
      ))}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  content: { paddingHorizontal: space.xl, gap: space.lg },
})
