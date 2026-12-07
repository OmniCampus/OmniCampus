import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import MapPage from './MapPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
  markers: [] as { radius: number; tooltip: string; permanent: boolean; click?: () => void }[],
}))

vi.mock('./api', () => ({ api: mocks.api, getSession: mocks.getSession }))

// Leaflet needs a real browser geometry; the page is tested through its own DOM and the calls it makes on the map.
vi.mock('leaflet', () => {
  const circleMarker = (_at: unknown, options: { radius: number }) => {
    const drawn: { radius: number; tooltip: string; permanent: boolean; click?: () => void } = {
      radius: options.radius, tooltip: '', permanent: false,
    }
    mocks.markers.push(drawn)
    const marker = {
      bindTooltip(text: string, opts: { permanent: boolean }) {
        drawn.tooltip = text
        drawn.permanent = opts.permanent
        return marker
      },
      bindPopup: () => marker,
      on(event: string, handler: () => void) {
        if (event === 'click') {
          drawn.click = handler
        }
        return marker
      },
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

  it('fetches the terminals on mount and again 20 seconds later', async () => {
    vi.useFakeTimers()
    mocks.api.mockResolvedValue(TERMINALS)

    render(<MapPage />)
    await act(async () => undefined)
    expect(mocks.api).toHaveBeenCalledTimes(1)
    expect(mocks.api).toHaveBeenCalledWith('/api/terminals')

    await act(async () => {
      vi.advanceTimersByTime(20_000)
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

  /** US-03: the bikes of the Library, one of each offer the server reports. */
  const LIBRARY_DETAILS = {
    id: 'lib', name: 'Library', docks: 12, freeDocks: 9,
    bikes: [
      { id: 'b1', frameNumber: 'UVS-0001', type: 'E_BIKE', batteryPct: 80, offer: 'AVAILABLE', reservable: true },
      { id: 'b2', frameNumber: 'UVS-0002', type: 'CARGO_BIKE', batteryPct: 15, offer: 'CHARGING', reservable: false },
      { id: 'b3', frameNumber: 'UVS-0003', type: 'E_BIKE', batteryPct: null, offer: 'UNAVAILABLE', reservable: false },
    ],
  }

  function serve() {
    mocks.api.mockImplementation((path: string) =>
      Promise.resolve(path === '/api/terminals/lib' ? LIBRARY_DETAILS : TERMINALS))
  }

  it('opens the details of a terminal from the list, with each bike\'s type, battery and state in words', async () => {
    serve()

    render(<MapPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Bikes at Library' }))

    const details = await screen.findByRole('region', { name: 'Terminal details' })
    expect(mocks.api).toHaveBeenCalledWith('/api/terminals/lib')
    expect(await within(details).findByText('9 of 12 docks free')).toBeInTheDocument()
    const rows = within(details).getAllByRole('row').slice(1)
    expect(rows.map((row) => row.textContent)).toEqual([
      'UVS-0001e-bike80%available',
      'UVS-0002cargo-bike15%charging: battery too low to reserve',
      'UVS-0003e-bikeunknownunavailable: no recent telemetry',
    ])
  })

  it('opens the details from the terminal\'s marker on the map, and closes them', async () => {
    serve()

    render(<MapPage />)
    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    act(() => mocks.markers[0].click?.())

    const details = await screen.findByRole('region', { name: 'Terminal details' })
    expect(await within(details).findByRole('heading', { name: 'Library' })).toBeInTheDocument()
    fireEvent.click(within(details).getByRole('button', { name: 'Close the details' }))
    expect(screen.queryByRole('region', { name: 'Terminal details' })).not.toBeInTheDocument()
  })

  it('shows an alert when the details cannot be loaded', async () => {
    mocks.api.mockImplementation((path: string) =>
      path === '/api/terminals/lib' ? Promise.reject(new Error('terminal not found')) : Promise.resolve(TERMINALS))

    render(<MapPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Bikes at Library' }))

    const details = await screen.findByRole('region', { name: 'Terminal details' })
    expect(await within(details).findByRole('alert')).toHaveTextContent('Error: terminal not found')
  })
})
