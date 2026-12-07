import { File, Paths } from 'expo-file-system'
import * as Sharing from 'expo-sharing'
import type { ExportFile } from '@evalio/shared'

function blobToText(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result ?? ''))
    reader.onerror = () => reject(reader.error ?? new Error('Lecture impossible'))
    reader.readAsText(blob)
  })
}

/**
 * Export RGPD (`GET /api/me/export`) : fichier JSON écrit dans le cache de l'app puis proposé à la feuille de
 * partage du système (Fichiers, AirDrop, mail…). Le fichier temporaire est supprimé ensuite.
 */
export async function shareExport({ blob, filename }: ExportFile): Promise<void> {
  const safeName = filename.replace(/[^\w.-]+/g, '_') || 'evalio-export.json'
  const file = new File(Paths.cache, safeName)
  if (file.exists) file.delete()
  file.create()
  file.write(await blobToText(blob))
  try {
    if (await Sharing.isAvailableAsync()) {
      await Sharing.shareAsync(file.uri, {
        mimeType: 'application/json',
        dialogTitle: 'Exporter mes données',
        UTI: 'public.json',
      })
    }
  } finally {
    if (file.exists) file.delete()
  }
}
