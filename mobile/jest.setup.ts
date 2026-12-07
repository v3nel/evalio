/* Mocks des modules natifs absents de l'environnement Jest. */

jest.mock('expo-secure-store', () => {
  const store = new Map<string, string>()
  return {
    getItemAsync: jest.fn(async (key: string) => store.get(key) ?? null),
    setItemAsync: jest.fn(async (key: string, value: string) => {
      store.set(key, value)
    }),
    deleteItemAsync: jest.fn(async (key: string) => {
      store.delete(key)
    }),
    __reset: () => store.clear(),
  }
})

jest.mock('expo-notifications', () => ({
  getPermissionsAsync: jest.fn(async () => ({ granted: false, canAskAgain: true })),
  requestPermissionsAsync: jest.fn(async () => ({ granted: true, canAskAgain: true })),
  scheduleNotificationAsync: jest.fn(async () => 'notification-id'),
}))

jest.mock('@expo-google-fonts/inter', () => ({
  useFonts: () => [true, null],
  Inter_400Regular: 0,
  Inter_500Medium: 0,
  Inter_600SemiBold: 0,
  Inter_700Bold: 0,
}))

jest.mock('react-native-webview', () => {
  const { View } = jest.requireActual('react-native')
  return { WebView: View }
})

jest.mock('expo-sharing', () => ({
  isAvailableAsync: jest.fn(async () => true),
  shareAsync: jest.fn(async () => undefined),
}))

jest.mock('expo-file-system', () => {
  class File {
    uri = 'file:///cache/export.json'
    exists = false
    create() {
      this.exists = true
    }
    write() {}
    delete() {
      this.exists = false
    }
  }
  return { File, Paths: { cache: 'file:///cache' } }
})

beforeEach(() => {
  ;(jest.requireMock('expo-secure-store') as { __reset: () => void }).__reset()
})
