import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter, Route, Routes, useParams } from 'react-router-dom'
import MapPage from './MapPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
  logout: vi.fn(),
  homePath: vi.fn((role: string) =>
    role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`),
  markers: [] as { radius: number; tooltip: string; permanent: boolean; click?: () => void }[],
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: mocks.logout,
  homePath: mocks.homePath,
}))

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

function DetailsStub() {
  return <p>Details page of {useParams().id}</p>
}

/** The map inside the SPA's router, with the details route it links to. */
function renderMap() {
  return render(
    <MemoryRouter initialEntries={['/map']}>
      <Routes>
        <Route path="/map" element={<MapPage />} />
        <Route path="/terminals/:id" element={<DetailsStub />} />
      </Routes>
    </MemoryRouter>
  )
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

    renderMap()

    const entries = await screen.findAllByRole('listitem')
    expect(entries).toHaveLength(TERMINALS.length)
    expect(entries[0]).toHaveTextContent('Library — 2 bikes available, 10 free docks, available')
    expect(entries[1]).toHaveTextContent('1 bike available, 0 free docks, full: no free dock')
    expect(entries[2]).toHaveTextContent('0 bikes available, 12 free docks, empty: no bike to take')
  })

  it('uses singular words for one bike and one free dock', async () => {
    mocks.api.mockResolvedValue([{ ...TERMINALS[0], availableBikes: 1, freeDocks: 1 }])

    renderMap()

    const entry = await screen.findByRole('listitem')
    expect(entry).toHaveTextContent('1 bike available, 1 free dock, available')
    expect(screen.getByRole('button', { name: /^Library available 1 bike · 1 free dock/ })).toBeInTheDocument()
  })

  it('filters the terminals by bike type through the API (US-01)', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals?type=CARGO_BIKE'
      ? Promise.resolve([{ ...TERMINALS[0], availableBikes: 1 }])
      : Promise.resolve(TERMINALS))

    renderMap()
    await screen.findByRole('button', { name: /^Library available/ })
    fireEvent.change(screen.getByLabelText('Bike type'), { target: { value: 'CARGO_BIKE' } })

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/terminals?type=CARGO_BIKE'))
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1))
  })

  it('makes every list entry a button with an accessible name', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()

    expect(await screen.findByRole('button', { name: /^Library available 2 bikes · 10 free docks/ })).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: /free docks/ })).toHaveLength(TERMINALS.length)
  })

  it('fetches the terminals on mount and again 20 seconds later', async () => {
    vi.useFakeTimers()
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()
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

    renderMap()

    expect(await screen.findAllByRole('listitem')).toHaveLength(TERMINALS.length)
    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    expect(screen.queryByText(/Sports Complex/)).not.toBeInTheDocument()
  })

  it('says the terminals are loading instead of showing an empty fleet', () => {
    mocks.api.mockReturnValue(new Promise(() => undefined))

    renderMap()

    expect(screen.getByRole('status')).toHaveTextContent(/loading the terminals/i)
  })

  it('says when there is no terminal to show', async () => {
    mocks.api.mockResolvedValue([])

    renderMap()

    expect(await screen.findByText(/no terminal is registered/i)).toBeInTheDocument()
    expect(screen.queryByText(/loading the terminals/i)).not.toBeInTheDocument()
  })

  it('shows an alert when the terminals cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('backend is down'))

    renderMap()

    expect(await screen.findByRole('alert')).toHaveTextContent('Error: backend is down')
  })

  it('shows the counts and the state in words on every marker label', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()

    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    expect(mocks.markers.map((marker) => `${marker.tooltip}/${marker.permanent}`)).toEqual([
      '2 bikes · 10 docks — available/true',
      '1 bike · 0 docks — full/true',
      '0 bikes · 12 docks — empty/true',
    ])
    expect(mocks.markers[1].radius).toBeGreaterThan(mocks.markers[0].radius)
    expect(mocks.markers[2].radius).toBeGreaterThan(mocks.markers[0].radius)
  })

  it('links each terminal of the list to its details page, without the map (US-03)', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()

    const link = await screen.findByRole('link', { name: 'Bikes at Library' })
    expect(link).toHaveAttribute('href', '/terminals/lib')
    fireEvent.click(link)
    expect(await screen.findByText('Details page of lib')).toBeInTheDocument()
  })

  it('opens the details page from the terminal\'s marker on the map', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()
    await waitFor(() => expect(mocks.markers).toHaveLength(TERMINALS.length))
    act(() => mocks.markers[1].click?.())

    expect(await screen.findByText('Details page of eng')).toBeInTheDocument()
  })

  it('offers the nearest-terminal search with the active terminals as starting points (US-04)', async () => {
    mocks.api.mockResolvedValue(TERMINALS)

    renderMap()

    const from = screen.getByLabelText('Starting from')
    await waitFor(() => expect(within(from).getAllByRole('option').map((o) => o.textContent))
      .toEqual(['my location', ...TERMINALS.filter((t) => t.active).map((t) => t.name)]))
  })
})
