import { useEffect } from 'react'
import {
  Inter_400Regular,
  Inter_500Medium,
  Inter_600SemiBold,
  Inter_700Bold,
  useFonts,
} from '@expo-google-fonts/inter'
import { Stack } from 'expo-router'
import * as SplashScreen from 'expo-splash-screen'
import { StatusBar } from 'expo-status-bar'
import * as SystemUI from 'expo-system-ui'
import { AppProviders } from '@/providers/AppProviders'
import { useTheme } from '@/theme/ThemeProvider'

void SplashScreen.preventAutoHideAsync().catch(() => undefined)

function RootStack() {
  const { scheme, colors } = useTheme()
  useEffect(() => {
    void SystemUI.setBackgroundColorAsync(colors.bg).catch(() => undefined)
  }, [colors.bg])
  return (
    <>
      <StatusBar style={scheme === 'dark' ? 'light' : 'dark'} />
      <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.bg } }}>
        <Stack.Screen name="(tabs)" />
        <Stack.Screen name="connexion" options={{ animation: 'fade' }} />
        <Stack.Screen name="connexion-ent" options={{ presentation: 'modal' }} />
        <Stack.Screen name="confidentialite" />
      </Stack>
    </>
  )
}

export default function RootLayout() {
  // Inter est embarquée dans l'app (aucun appel réseau à Google Fonts).
  const [loaded, error] = useFonts({
    Inter_400Regular,
    Inter_500Medium,
    Inter_600SemiBold,
    Inter_700Bold,
  })
  const ready = loaded || Boolean(error)

  useEffect(() => {
    if (ready) void SplashScreen.hideAsync().catch(() => undefined)
  }, [ready])

  if (!ready) return null
  return (
    <AppProviders>
      <RootStack />
    </AppProviders>
  )
}
