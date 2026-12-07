import { useEffect, useState } from 'react'
import { AccessibilityInfo, Animated, StyleSheet, View } from 'react-native'
import { isNetworkError, isNotFound } from '@evalio/shared'
import { AppText } from '@/components/AppText'
import { Button } from '@/components/ui'
import { useTheme } from '@/theme/ThemeProvider'
import { radius, space } from '@/theme/tokens'

/** Bloc gris pulsé (respecte « Réduire les animations »). */
export function SkeletonBlock({
  height,
  width = '100%',
}: {
  height: number
  width?: number | `${number}%`
}) {
  const { colors } = useTheme()
  const [opacity] = useState(() => new Animated.Value(1))
  useEffect(() => {
    let loop: Animated.CompositeAnimation | undefined
    let cancelled = false
    void AccessibilityInfo.isReduceMotionEnabled().then((reduce) => {
      if (reduce || cancelled) return
      loop = Animated.loop(
        Animated.sequence([
          Animated.timing(opacity, { toValue: 0.5, duration: 700, useNativeDriver: true }),
          Animated.timing(opacity, { toValue: 1, duration: 700, useNativeDriver: true }),
        ]),
      )
      loop.start()
    })
    return () => {
      cancelled = true
      loop?.stop()
    }
  }, [opacity])
  return (
    <Animated.View
      style={{ height, width, opacity, borderRadius: radius.lg, backgroundColor: colors.surface }}
    />
  )
}

/** Squelette d'écran : annoncé une fois aux lecteurs d'écran, blocs masqués. */
export function ScreenSkeleton({ label = 'Chargement…' }: { label?: string }) {
  return (
    <View
      style={styles.skeleton}
      accessible
      accessibilityRole="progressbar"
      accessibilityLabel={label}
      testID="skeleton"
    >
      <SkeletonBlock height={28} width="60%" />
      <SkeletonBlock height={120} />
      <SkeletonBlock height={24} width="40%" />
      <SkeletonBlock height={64} />
      <SkeletonBlock height={64} />
      <SkeletonBlock height={64} />
    </View>
  )
}

export function errorMessage(error: unknown): { title: string; body: string } {
  if (isNetworkError(error)) {
    return {
      title: 'Connexion impossible',
      body: 'Evalio ne répond pas. Vérifiez votre connexion internet puis réessayez.',
    }
  }
  if (isNotFound(error)) {
    return {
      title: 'Élément introuvable',
      body: 'Cette page n’existe pas ou n’est plus disponible.',
    }
  }
  return {
    title: 'Une erreur est survenue',
    body: 'Le chargement a échoué. Réessayez dans quelques instants.',
  }
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { title, body } = errorMessage(error)
  return (
    <View style={styles.centered} accessibilityRole="alert">
      <AppText variant="section" accessibilityRole="header">
        {title}
      </AppText>
      <AppText variant="body" tone="muted" style={styles.text}>
        {body}
      </AppText>
      {onRetry ? <Button label="Réessayer" variant="secondary" onPress={onRetry} /> : null}
    </View>
  )
}

export function EmptyState({ title, body }: { title: string; body: string }) {
  const { colors } = useTheme()
  return (
    <View style={[styles.empty, { borderColor: colors.border }]}>
      <AppText variant="bodyStrong">{title}</AppText>
      <AppText variant="caption" tone="muted">
        {body}
      </AppText>
    </View>
  )
}

const styles = StyleSheet.create({
  skeleton: { gap: space.lg, padding: space.lg },
  centered: { gap: space.md, padding: space.xl, alignItems: 'stretch' },
  text: { marginBottom: space.sm },
  empty: {
    gap: space.xs,
    padding: space.lg,
    borderWidth: 1,
    borderStyle: 'dashed',
    borderRadius: radius.lg,
  },
})
