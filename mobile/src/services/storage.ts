import * as SecureStore from 'expo-secure-store'

/**
 * Petites préférences locales (thème, notes déjà signalées). Rien de sensible : ni mot de passe, ni jeton,
 * ni cookie (le cookie de session reste dans le magasin natif du système). Keychain / Keystore via
 * `expo-secure-store` pour ne pas ajouter une dépendance de stockage de plus.
 */
export const storageKeys = {
  theme: 'evalio.theme',
  seenGrades: 'evalio.notes-vues',
} as const

export async function readItem(key: string): Promise<string | null> {
  try {
    return await SecureStore.getItemAsync(key)
  } catch {
    return null
  }
}

export async function writeItem(key: string, value: string | null): Promise<void> {
  try {
    if (value === null) await SecureStore.deleteItemAsync(key)
    else await SecureStore.setItemAsync(key, value)
  } catch {
    // Préférence non essentielle : on ignore l'échec (simulateur sans trousseau, etc.).
  }
}
