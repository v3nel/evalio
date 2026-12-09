import js from '@eslint/js'
import globals from 'globals'
import tseslint from 'typescript-eslint'
import eslintConfigPrettier from 'eslint-config-prettier'
import { defineConfig } from 'eslint/config'

export default defineConfig([
  {
    files: ['**/*.ts'],
    extends: [js.configs.recommended, tseslint.configs.recommended],
    languageOptions: {
      // Code consommé par le navigateur et par React Native : pas de globales Node.
      globals: globals['shared-node-browser'],
    },
    rules: {
      // Le paquet ne doit rien journaliser : les réponses de l'API contiennent des données personnelles.
      'no-console': 'error',
    },
  },
  eslintConfigPrettier,
])
