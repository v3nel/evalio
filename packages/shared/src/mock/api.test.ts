import { describe, expect, it } from 'vitest'
import { isUnauthorized } from '../errors'
import { createMockApi, createMemorySession } from './api'

describe('createMockApi', () => {
  it('refuse les appels sans session puis répond après la connexion', async () => {
    const api = createMockApi({ session: createMemorySession(), latency: () => 0 })
    await expect(api.getMe()).rejects.toSatisfy(isUnauthorized)
    await api.loginWithCas('/')
    await expect(api.getMe()).resolves.toMatchObject({ firstName: 'Camille' })
    await api.logout()
    await expect(api.getDashboard('s1-2026')).rejects.toSatisfy(isUnauthorized)
  })

  it('enregistre les paramètres', async () => {
    const api = createMockApi({ session: createMemorySession(true), latency: () => 0 })
    await expect(api.updateSettings({ theme: 'dark' })).resolves.toMatchObject({ theme: 'dark' })
    await expect(api.getSettings()).resolves.toMatchObject({ theme: 'dark' })
  })
})
