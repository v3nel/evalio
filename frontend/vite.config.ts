/// <reference types="vitest/config" />
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

const __dirname = path.dirname(fileURLToPath(import.meta.url))

/**
 * `VITE_API_MODE` (`mock` | `http`) ; à défaut l'ancien `VITE_USE_MOCK` ; à défaut `mock` en dev et `http`
 * pour un build. Injecté comme constante pour que le mock disparaisse du bundle de production.
 */
function apiMode(env: Record<string, string>, command: 'serve' | 'build'): 'mock' | 'http' {
  if (env.VITE_API_MODE === 'mock' || env.VITE_API_MODE === 'http') return env.VITE_API_MODE
  if (env.VITE_USE_MOCK === 'true') return 'mock'
  if (env.VITE_USE_MOCK === 'false') return 'http'
  return command === 'build' ? 'http' : 'mock'
}

export default defineConfig(({ mode, command }) => {
  const env = loadEnv(mode, __dirname, 'VITE_')
  return {
    plugins: [react(), tailwindcss()],
    define: {
      __API_MODE__: JSON.stringify(apiMode(env, command)),
    },
    resolve: {
      alias: {
        '@': path.resolve(__dirname, './src'),
      },
    },
    server: {
      proxy: {
        '/api': {
          target: 'http://localhost:8080',
          changeOrigin: true,
        },
      },
    },
    test: {
      environment: 'jsdom',
      globals: false,
      setupFiles: ['./src/test/setup.ts'],
      include: ['src/**/*.test.{ts,tsx}'],
      css: false,
      restoreMocks: true,
    },
  }
})
