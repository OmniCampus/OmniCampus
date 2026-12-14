import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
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

const BIKE = { id: 'b-9', frameNumber: 'UVS-0009', type: 'E_BIKE', batteryPct: 80, offer: 'AVAILABLE' }

const LIB_WITH_BIKE = { ...LIB_DETAILS, bikes: [BIKE] }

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

  it('shows the bike id that the ticket form asks for', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([TERMINAL])
      : Promise.resolve(LIB_WITH_BIKE))

    renderPage()

    expect(await screen.findByText('b-9')).toBeInTheDocument()
  })

  it('never shows the bikes of the previous terminal after switching', async () => {
    let resolveOld: (value: unknown) => void = () => undefined
    const oldDetails = { ...LIB_DETAILS, id: 'old', name: 'Old', bikes: [{ ...BIKE, id: 'b-old', frameNumber: 'UVS-OLD' }] }
    const newDetails = { ...LIB_DETAILS, id: 'new', name: 'New', bikes: [{ ...BIKE, id: 'b-new', frameNumber: 'UVS-NEW' }] }
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/terminals') {
        return Promise.resolve([{ ...TERMINAL, id: 'old', name: 'Old' }, { ...TERMINAL, id: 'new', name: 'New' }])
      }
      if (path === '/api/terminals/old') {
        return new Promise((resolve) => { resolveOld = resolve })
      }
      return Promise.resolve(newDetails)
    })

    renderPage()
    fireEvent.change(await screen.findByLabelText(/show bikes at/i), { target: { value: 'new' } })
    expect(await screen.findByText('UVS-NEW')).toBeInTheDocument()

    await act(async () => { resolveOld(oldDetails) })

    expect(screen.queryByText('UVS-OLD')).not.toBeInTheDocument()
    expect(screen.getByText('UVS-NEW')).toBeInTheDocument()
  })

  it('asks before retiring a bike', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([TERMINAL])
      : Promise.resolve(LIB_WITH_BIKE))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /retire/i }))

    expect(confirm).toHaveBeenCalled()
    expect(mocks.api).not.toHaveBeenCalledWith('/api/bikes/b-9/retire', { method: 'PATCH' })
    confirm.mockRestore()
  })

  it('shows the error without claiming the fleet is empty', async () => {
    mocks.api.mockRejectedValue(new Error('Access Denied'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Access Denied')
    expect(screen.queryByText(/no terminal is registered/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/no bike is docked/i)).not.toBeInTheDocument()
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

  function inspectionApi(answer: () => Promise<unknown>) {
    mocks.api.mockImplementation((path: string) => {
      switch (path) {
        case '/api/terminals': return Promise.resolve([TERMINAL])
        case '/api/bikes/damage-prices':
          return Promise.resolve([{ item: 'BRAKES', price: 25 }, { item: 'LIGHTS', price: 10 }])
        case '/api/bikes/b-9/inspection': return answer()
        default: return Promise.resolve(LIB_WITH_BIKE)
      }
    })
  }

  it('inspects a returned bike, recording damage from the price list', async () => {
    inspectionApi(() => Promise.resolve({ fines: [{ amount: 10, status: 'PAID' }], depositRefund: 40 }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Inspect UVS-0009' }))
    fireEvent.click(await screen.findByLabelText(/lights, 10\.00 EUR/i))
    fireEvent.click(screen.getByRole('button', { name: /finish inspection/i }))

    expect(await screen.findByText(
      'Bike UVS-0009 inspected, damage fined: 10.00 EUR, deposit refunded: 40.00 EUR.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/bikes/b-9/inspection', {
      method: 'POST', body: JSON.stringify({ damage: ['LIGHTS'] }),
    })
    expect(screen.queryByRole('button', { name: /finish inspection/i })).not.toBeInTheDocument()
  })

  it('inspects a bike without damage, after a ticked item was cleared', async () => {
    inspectionApi(() => Promise.resolve({ fines: [], depositRefund: null }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Inspect UVS-0009' }))
    const brakes = await screen.findByLabelText(/brakes/i)
    fireEvent.click(brakes)
    fireEvent.click(brakes)
    fireEvent.click(screen.getByRole('button', { name: /finish inspection/i }))

    expect(await screen.findByText('Bike UVS-0009 inspected, no damage.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/bikes/b-9/inspection', {
      method: 'POST', body: JSON.stringify({ damage: [] }),
    })
  })

  it('keeps the inspection open with its damage when the server refuses it', async () => {
    inspectionApi(() => Promise.reject(new Error('the bike has no return to inspect')))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Inspect UVS-0009' }))
    fireEvent.click(await screen.findByLabelText(/brakes/i))
    fireEvent.click(screen.getByRole('button', { name: /finish inspection/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('the bike has no return to inspect')
    expect(screen.getByLabelText(/brakes/i)).toBeChecked()
  })

  it('offers no inspection of a plan bike that was not returned', async () => {
    mocks.api.mockImplementation((path: string) => Promise.resolve(path === '/api/terminals' ? [TERMINAL]
      : { ...LIB_DETAILS, bikes: [BIKE, { ...BIKE, id: 'b-8', frameNumber: 'UVS-0008', offer: 'PLAN_BIKE' }] }))

    renderPage()

    expect(await screen.findByRole('button', { name: 'Inspect UVS-0009' })).toBeInTheDocument()
    expect(screen.getByText('UVS-0008')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Inspect UVS-0008' })).not.toBeInTheDocument()
  })

  it('takes away the result of an inspection when another terminal is chosen', async () => {
    inspectionApi(() => Promise.resolve({ fines: [], depositRefund: null }))
    const answer = mocks.api.getMockImplementation()!
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([TERMINAL, { ...TERMINAL, id: 'eng', name: 'Engineering' }]) : answer(path))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Inspect UVS-0009' }))
    fireEvent.click(await screen.findByRole('button', { name: /finish inspection/i }))
    expect(await screen.findByText('Bike UVS-0009 inspected, no damage.')).toBeInTheDocument()
    fireEvent.change(document.getElementById('fleet-terminal') as HTMLElement, { target: { value: 'eng' } })

    await waitFor(() => expect(screen.queryByText('Bike UVS-0009 inspected, no damage.')).not.toBeInTheDocument())
  })
})
