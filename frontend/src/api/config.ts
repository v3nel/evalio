/**
 * Choix de l'implémentation de l'API, figé au build (constante `__API_MODE__`, voir `vite.config.ts`).
 *
 * - `VITE_API_MODE=http` : API Spring réelle (défaut du build de production).
 * - `VITE_API_MODE=mock` : données en mémoire des maquettes Figma (défaut en `npm run dev`), sans backend.
 *
 * `VITE_USE_MOCK=true|false` (ancien nom, cité dans VEN-283) reste accepté si `VITE_API_MODE` est absent.
 */
export type ApiMode = 'mock' | 'http'

export const API_MODE: ApiMode = __API_MODE__

export const USE_MOCK = __API_MODE__ === 'mock'

/** Origine de l'API sans `/` final. Vide = même origine (Caddy en production, proxy Vite en dev). */
export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '')
