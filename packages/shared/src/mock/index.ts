/**
 * Données et API mock (maquettes Figma), exposées sous `@evalio/shared/mock` et non par l'index principal :
 * le bundle de production web ne les importe jamais (`VITE_API_MODE=http`).
 */
export * from './data'
export * from './api'
export * from './backend'
