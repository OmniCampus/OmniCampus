import { act, cleanup, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import MapPage from './MapPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
  markers: [] as { radius: number; tooltip: string; permanent: boolean }[],
}))

vi.mock('./api', () => ({ api: mocks.api, getSession: mocks.getSession }))

// Leaflet needs a real browser geometry; the page is tested through its own DOM and the calls it makes on the map.
vi.mock('leaflet', () => {
  const circleMarker = (_at: unknown, options: { radius: number }) => {
    const drawn = { radius: options.radius, tooltip: '', permanent: false }
    mocks.markers.push(drawn)
    const marker = {
      bindTooltip(text: string, opts: { permanent: boolean }) {
        drawn.tooltip = text
        drawn.permanent = opts.permanent
        return marker
      },
      bindPopup: () => marker,
      addTo: () => marker,
      setLatLng: () => marker,
      setRadius(radius: number) {
        drawn.radius = radius
        return marker
      },
      setPopupContent: () => marker,
      setTooltipContent(text: string) {
        drawn.tooltip = text
        return marker
      },
      remove: () => undefined,
    }
    return marker
  }
  const map = () => ({ setView: () => map(), remove: () => undefined })
  return { default: { map, tileLayer: () => ({ addTo: () => undefined }), circleMarker } }
})

const TERMINALS = [
  {
    id: 'lib', name: 'Library', availableBikes: 2, freeDocks: 10,
    latitude: 40.63, longitude: -8.65, availability: 'AVAILABLE', active: true,
  },
  {
    id: 'eng', name: 'Engineering', availableBikes: 1, freeDocks: 0,
    latitude: 40.64, longitude: -8.66, availability: 'FULL', active: true,
  },
  {
    id: 'stn', name: 'Train Station', availableBikes: 0, freeDocks: 12,
    latitude: 40.65, longitude: -8.67, availability: 'EMPTY', active: true,
  },
]

/** An operator can read the deactivated terminals too (GET /api/terminals); the map is for riders. */
const DEACTIVATED = {
  id: 'spr', name: 'Sports Complex', availableBikes: 4, freeDocks: 8,
  latitude: 40.62, longitude: -8.64, availability: 'AVAILABLE', active: false,
}

describe('MapPage', () => {
  beforeEach(() => {
    mocks.markers.length = 0
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 'token', email: 'rider@uvs.example', role: 'END_USER' })
  })

  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('lists one entry per terminal with its counts and its state in words', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    render(<MapPage />)

    const entries = await screen.findAllByRole('listitem')
    expect(entries).toHaveLength(TERMINALS.length)
    expect(entries[0]).toHaveTextContent('Library — 2 bikes available, 10 free docks, available')
    expect(entries[1]).toHaveTextContent('1 bikes available, 0 free docks, full: no free dock')
    expect(entries[2]).toHaveTextContent('0 bikes available, 12 free docks, empty: no bike to take')
  })

  it('makes every list entry a button with an accessible name', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    render(<MapPage />)

    expect(await screen.findByRole('button', { name: /^Library — 2 bikes available/ })).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: /bikes available/ })).toHaveLength(TERMINALS.length)
  })

  it('fetches the terminals on mount and again 30 seconds later', async () => {
    vi.useFakeTimers()
    mocks.api.mockResolvedValue(TERMINALS)

    render(<MapPage />)
    await act(async () => undefined)
    expect(mocks.api).toHaveBeenCalledTimes(1)
    expect(mocks.api).toHaveBeenCalledWith('/api/terminals')

    await act(async () => {
      vi.advanceTimersByTime(30_000)
    })
    expect(mocks.api).toHaveBeenCalledTimes(2)
  })

  it('neither draws nor lists a deactivated terminal', async () => {
    mocks.api.mockResolvedValue([...TERMINALS, DEACTIVATED])

    render(<MapPage />)

    expect(await screen.findAllByRole('listitem')).toHaveLength(TERMINALS.length)
    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    expect(screen.queryByText(/Sports Complex/)).not.toBeInTheDocument()
  })

  it('shows an alert when the terminals cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('backend is down'))

    render(<MapPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Error: backend is down')
  })

  it('shows the counts and the state in words on every marker label', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    render(<MapPage />)

    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    expect(mocks.markers.map((marker) => `${marker.tooltip}/${marker.permanent}`)).toEqual([
      '2 bikes · 10 docks — available/true',
      '1 bike · 0 docks — full/true',
      '0 bikes · 12 docks — empty/true',
    ])
    expect(mocks.markers[1].radius).toBeGreaterThan(mocks.markers[0].radius)
    expect(mocks.markers[2].radius).toBeGreaterThan(mocks.markers[0].radius)
  })
})
