import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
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
        <Route path="/activity" element={<p>Activity page</p>} />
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

  it('counts every docked bike, also the types the server hides from this group', async () => {
    // A student restricted from cargo bikes sees one e-bike listed, but two docks hold bikes: 12 docks, 10 free.
    mocks.api.mockResolvedValue({ ...LIBRARY, freeDocks: 10, bikes: [LIBRARY.bikes[0]] })

    renderDetails()

    expect(await screen.findByText('2 docked · 10 free')).toBeInTheDocument()
  })

  it('says when no bike is in the docks', async () => {
    mocks.api.mockResolvedValue({ ...LIBRARY, freeDocks: 12, bikes: [] })

    renderDetails()

    expect(await screen.findByText('No bike in its docks.')).toBeInTheDocument()
  })

  it('lets an end user report a problem with a bike, and nobody else', async () => {
    mocks.api.mockResolvedValue(LIBRARY)

    const page = renderDetails()
    expect(await screen.findByRole('link', { name: /report a problem/i }))
      .toHaveAttribute('href', '/problems?terminal=lib')

    page.unmount()
    mocks.getSession.mockReturnValue({ token: 'token', email: 'op@uvs.example', role: 'OPERATOR' })
    renderDetails()
    await screen.findByRole('heading', { level: 1, name: 'Library' })
    expect(screen.queryByRole('link', { name: /report a problem/i })).not.toBeInTheDocument()
  })

  it('does not offer to reserve bikes to staff who cannot reserve', async () => {
    mocks.api.mockResolvedValue(LIBRARY)
    mocks.getSession.mockReturnValue({ token: 'token', email: 'op@uvs.example', role: 'OPERATOR' })

    renderDetails()

    await screen.findByRole('heading', { level: 1, name: 'Library' })
    expect(screen.queryByRole('heading', { name: /reserve a bike/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /reserve uvs-0001/i })).not.toBeInTheDocument()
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

  it('does not repeat hardcoded policy limits in the help text', async () => {
    mocks.api.mockResolvedValue(LIBRARY)

    renderDetails()
    expect(await screen.findByText('4 of 12 docks free')).toBeInTheDocument()
    expect(screen.queryByText(/≥ 20%/)).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /reserve uvs-0001/i }))
    expect(screen.queryByText(/120 minutes/)).not.toBeInTheDocument()
    expect(screen.queryByText(/24 hours/)).not.toBeInTheDocument()
  })

  it('reserves an available bike for the chosen period', async () => {
    mocks.api.mockImplementation((path: string) =>
      path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.resolve({ id: 'r1', status: 'CONFIRMED' }))

    renderDetails()
    fireEvent.click(await screen.findByRole('button', { name: /reserve uvs-0001/i }))
    fireEvent.change(screen.getByLabelText(/start/i), { target: { value: '2026-12-09T14:00' } })
    fireEvent.change(screen.getByLabelText(/end/i), { target: { value: '2026-12-09T15:30' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/reservations', {
      method: 'POST',
      body: JSON.stringify({
        bikeId: 'b1',
        start: new Date('2026-12-09T14:00').toISOString(),
        end: new Date('2026-12-09T15:30').toISOString(),
      }),
    }))
    expect(await screen.findByRole('status')).toHaveTextContent(/reservation confirmed/i)
  })

  it('refreshes the dock after reserving so the reserved bike no longer looks available', async () => {
    let loads = 0
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/terminals/lib') {
        loads += 1
        return Promise.resolve(loads === 1 ? LIBRARY : {
          ...LIBRARY,
          freeDocks: 3,
          bikes: [{ ...LIBRARY.bikes[0], offer: 'RESERVED' }, ...LIBRARY.bikes.slice(1)],
        })
      }
      return Promise.resolve({ id: 'r1', status: 'CONFIRMED' })
    })

    renderDetails()
    fireEvent.click(await screen.findByRole('button', { name: /reserve uvs-0001/i }))
    fireEvent.change(screen.getByLabelText(/start/i), { target: { value: '2026-12-09T14:00' } })
    fireEvent.change(screen.getByLabelText(/end/i), { target: { value: '2026-12-09T15:30' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm/i }))

    expect(await screen.findByRole('status')).toHaveTextContent(/reservation confirmed/i)
    await waitFor(() => expect(screen.getByText('3 of 12 docks free')).toBeInTheDocument())
    expect(within(screen.getByRole('table')).getAllByRole('row')[1]).toHaveTextContent('reserved')
    expect(mocks.api.mock.calls.filter(([path]) => path === '/api/terminals/lib')).toHaveLength(2)
  })

  it('starts an immediate ride on an available bike', async () => {
    mocks.api.mockImplementation((path: string) =>
      path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.resolve({ id: 'r1', status: 'IN_PROGRESS' }))

    renderDetails()
    fireEvent.click(await screen.findByRole('button', { name: /start now with uvs-0001/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides', {
      method: 'POST',
      body: JSON.stringify({ bikeId: 'b1' }),
    }))
    expect(await screen.findByText('Activity page')).toBeInTheDocument()
  })

  it('shows the server message when an immediate ride is rejected', async () => {
    mocks.api.mockImplementation((path: string) =>
      path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.reject(new Error('unpaid fines')))

    renderDetails()
    fireEvent.click(await screen.findByRole('button', { name: /start now with uvs-0001/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('unpaid fines')
  })

  it.each(['OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER', 'ADMIN'])(
    'does not offer an immediate ride start to %s', async (role) => {
      mocks.getSession.mockReturnValue({ token: 'token', email: 'staff@uvs.example', role })
      mocks.api.mockResolvedValue(LIBRARY)

      renderDetails()

      expect(await screen.findByRole('heading', { level: 1, name: 'Library' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /start now/i })).not.toBeInTheDocument()
    })

  it('shows the server message when the reservation is rejected', async () => {
    mocks.api.mockImplementation((path: string) =>
      path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.reject(new Error('maximum duration exceeded')))

    renderDetails()
    fireEvent.click(await screen.findByRole('button', { name: /reserve uvs-0001/i }))
    fireEvent.click(screen.getByRole('button', { name: /confirm/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('maximum duration exceeded')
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
