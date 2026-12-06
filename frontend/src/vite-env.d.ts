/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** `http` (API Spring) ou `mock` (données en mémoire). Défaut : `mock` en dev, `http` en build. */
  readonly VITE_API_MODE?: 'mock' | 'http'
  /** Ancien interrupteur, remplacé par `VITE_API_MODE`. */
  readonly VITE_USE_MOCK?: string
  /** Origine de l'API ; vide = même origine. */
  readonly VITE_API_BASE_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

/** Mode d'API résolu au build par `vite.config.ts`. */
declare const __API_MODE__: 'mock' | 'http'
