import { afterEach, describe, expect, it, vi } from 'vitest'
import { api } from './api'

describe('api', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('keeps the nearest terminals of a full terminal in the Problem Details error', async () => {
    const nearest = [{ id: 'lib', name: 'Library', freeDocks: 4, distanceMeters: 120 }]
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 409,
      json: async () => ({ status: 409, detail: 'terminal is full', nearestTerminals: nearest }),
    }))

    let error: (Error & { nearestTerminals?: unknown }) | undefined
    try {
      await api('/api/rides/r-1', { method: 'PATCH' })
    } catch (e) {
      error = e as Error & { nearestTerminals?: unknown }
    }

    expect(error?.message).toBe('terminal is full')
    expect(error?.nearestTerminals).toEqual(nearest)
  })
})
