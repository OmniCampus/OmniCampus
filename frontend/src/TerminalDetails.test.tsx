import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import TerminalDetails from './TerminalDetails'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
  logout: vi.fn(),
  homePath: vi.fn((role: string) =>
    role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`),
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: mocks.logout,
  homePath: mocks.homePath,
}))

/** US-03: the bikes of the Library, one of each offer the server reports. */
const LIBRARY = {
  id: 'lib', name: 'Library', docks: 12, freeDocks: 4,
  bikes: [
    { id: 'b1', frameNumber: 'UVS-0001', type: 'E_BIKE', batteryPct: 80, offer: 'AVAILABLE' },
    { id: 'b2', frameNumber: 'UVS-0002', type: 'CARGO_BIKE', batteryPct: 15, offer: 'CHARGING' },
    { id: 'b3', frameNumber: 'UVS-0003', type: 'E_BIKE', batteryPct: 10, offer: 'NOT_CHARGING' },
    { id: 'b4', frameNumber: 'UVS-0004', type: 'E_BIKE', batteryPct: null, offer: 'NO_RECENT_TELEMETRY' },
    { id: 'b5', frameNumber: 'UVS-0005', type: 'E_BIKE', batteryPct: 70, offer: 'RESERVED' },
    { id: 'b6', frameNumber: 'UVS-0006', type: 'E_BIKE', batteryPct: 90, offer: 'IN_MAINTENANCE' },
    { id: 'b7', frameNumber: 'UVS-0007', type: 'ADAPTED_BIKE', batteryPct: 90, offer: 'PLAN_BIKE' },
    { id: 'b8', frameNumber: 'UVS-0008', type: 'E_BIKE', batteryPct: 90, offer: 'UNAVAILABLE' },
  ],
}

function renderDetails(id = 'lib') {
  return render(
    <MemoryRouter initialEntries={[`/terminals/${id}`]}>
      <Routes>
        <Route path="/terminals/:id" element={<TerminalDetails />} />
        <Route path="/map" element={<p>Map page</p>} />
        <Route path="/login" element={<p>Login page</p>} />
      </Routes>
    </MemoryRouter>
  )
}

describe('TerminalDetails', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 'token', email: 'rider@uvs.example', role: 'END_USER' })
  })

  afterEach(cleanup)

  it('lists every bike of the terminal with its type, battery and state in words, and its free docks', async () => {
    mocks.api.mockResolvedValue(LIBRARY)

    renderDetails()

    expect(await screen.findByText('4 of 12 docks free')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/terminals/lib')
    const rows = within(screen.getByRole('table')).getAllByRole('row').slice(1)
    expect(rows.map((row) => row.textContent)).toEqual([
      'UVS-0001e-bike80%available',
      'UVS-0002cargo-bike15%charging: battery too low to reserve',
      'UVS-0003e-bike10%not charging: battery too low to reserve',
      'UVS-0004e-bikeunknownunavailable: no recent telemetry',
      'UVS-0005e-bike70%reserved',
      'UVS-0006e-bike90%in maintenance',
      'UVS-0007adapted-bike90%held for rental plans',
      'UVS-0008e-bike90%unavailable',
    ])
  })

  it('moves the focus to the terminal name once the details are loaded', async () => {
    mocks.api.mockResolvedValue(LIBRARY)

    renderDetails()

    const heading = await screen.findByRole('heading', { level: 1, name: 'Library' })
    // The heading is focused by an effect that runs after the render that shows it.
    await waitFor(() => expect(heading).toHaveFocus())
  })

  it('says when no bike is in the docks', async () => {
    mocks.api.mockResolvedValue({ ...LIBRARY, freeDocks: 12, bikes: [] })

    renderDetails()

    expect(await screen.findByText('No bike in its docks.')).toBeInTheDocument()
  })

  it('links back to the map', async () => {
    mocks.api.mockResolvedValue(LIBRARY)

    renderDetails()

    expect(await screen.findByRole('link', { name: 'Back to the map' })).toHaveAttribute('href', '/map')
  })

  it('shows an alert when the details cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('terminal not found'))

    renderDetails('nope')

    expect(await screen.findByRole('alert')).toHaveTextContent('Error: terminal not found')
  })

  it('sends a visitor without a session to the login', async () => {
    mocks.getSession.mockReturnValue(null)

    renderDetails()

    expect(await screen.findByText('Login page')).toBeInTheDocument()
  })

  it('loads the details once and keeps them, although every read of the session is a new object', async () => {
    // As in the browser: getSession() parses sessionStorage on every call (SCRUM-26 found the page reloading forever).
    mocks.getSession.mockImplementation(() => ({ token: 'token', email: 'rider@uvs.example', role: 'END_USER' }))
    mocks.api.mockResolvedValue(LIBRARY)

    renderDetails()

    expect(await screen.findByText('4 of 12 docks free')).toBeInTheDocument()
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(screen.getByText('4 of 12 docks free')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledTimes(1)
  })
})
