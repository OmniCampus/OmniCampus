import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import OperatorFleetPage from './OperatorFleetPage'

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

const TERMINAL = {
  id: 'lib', name: 'Library', docks: 12, freeDocks: 12, availableBikes: 0, active: true,
}

const LIB_DETAILS = { id: 'lib', name: 'Library', docks: 12, freeDocks: 12, bikes: [] }

function renderPage() {
  return render(
    <MemoryRouter>
      <OperatorFleetPage />
    </MemoryRouter>,
  )
}

describe('OperatorFleetPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role: 'OPERATOR' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('registers a terminal and reloads the list', async () => {
    mocks.api.mockResolvedValue([])

    renderPage()
    fireEvent.change(screen.getByLabelText(/name/i), { target: { value: 'Library' } })
    fireEvent.change(screen.getByLabelText(/docks/i), { target: { value: '12' } })
    fireEvent.change(screen.getByLabelText(/latitude/i), { target: { value: '40.6303' } })
    fireEvent.change(screen.getByLabelText(/longitude/i), { target: { value: '-8.6575' } })
    fireEvent.click(screen.getByRole('button', { name: /register terminal/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/terminals', {
      method: 'POST',
      body: JSON.stringify({ name: 'Library', docks: 12, latitude: 40.6303, longitude: -8.6575 }),
    }))
  })

  it('registers a bike into the selected terminal', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([TERMINAL])
      : path === '/api/terminals/lib'
        ? Promise.resolve(LIB_DETAILS)
        : Promise.resolve({ id: 'b-101', frameNumber: 'UVS-0101' }))

    renderPage()
    fireEvent.change(await screen.findByLabelText(/^terminal$/i), { target: { value: 'lib' } })
    fireEvent.change(screen.getByLabelText(/frame number/i), { target: { value: 'UVS-0101' } })
    fireEvent.change(screen.getByLabelText(/^type$/i), { target: { value: 'E_BIKE' } })
    fireEvent.click(screen.getByRole('button', { name: /register bike/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/bikes', {
      method: 'POST',
      body: JSON.stringify({ frameNumber: 'UVS-0101', type: 'E_BIKE', usage: 'SHORT', terminalId: 'lib' }),
    }))
  })

  it('deactivates an active terminal', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([TERMINAL])
      : Promise.resolve(LIB_DETAILS))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /deactivate library/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/terminals/lib/deactivate', { method: 'PATCH' }))
  })

  it('shows the server message when a terminal cannot be deactivated', async () => {
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/terminals') {
        return Promise.resolve([TERMINAL])
      }
      if (path === '/api/terminals/lib/deactivate') {
        return Promise.reject(new Error('terminal holds bikes'))
      }
      return Promise.resolve(LIB_DETAILS)
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /deactivate library/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('terminal holds bikes')
  })
})
