import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import OperatorRelocationsPage from './OperatorRelocationsPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: vi.fn(),
  homePath: (role: string) => `/home/${role.toLowerCase()}`,
}))

const TERMINALS = [
  { id: 'lib', name: 'Library', freeDocks: 2, active: true },
  { id: 'eng', name: 'Engineering', freeDocks: 3, active: true },
  { id: 'full', name: 'Rectory', freeDocks: 0, active: true },
  { id: 'off', name: 'Old gate', freeDocks: 5, active: false },
]
const BIKES = [
  { id: 'b-1', frameNumber: 'UVS-0001', offer: 'AVAILABLE' },
  { id: 'b-3', frameNumber: 'UVS-0003', offer: 'IN_MAINTENANCE' },
  { id: 'b-4', frameNumber: 'UVS-0004', offer: 'PLAN_BIKE' },
  { id: 'b-5', frameNumber: 'UVS-0005', offer: 'RESERVED' },
  { id: 'b-6', frameNumber: 'UVS-0006', offer: 'UNAVAILABLE' },
]
const MOVING = { bikeId: 'b-2', frameNumber: 'UVS-0002', toTerminalId: 'eng', startedAt: '2026-12-14T10:00:00Z' }

function answers(moving: unknown[], change: () => Promise<unknown> = () => Promise.resolve({})) {
  mocks.api.mockImplementation((path: string, init?: RequestInit) => {
    if (init?.method) {
      return change()
    }
    switch (path) {
      case '/api/terminals': return Promise.resolve(TERMINALS)
      case '/api/bikes/in-transit': return Promise.resolve(moving)
      default: return Promise.resolve({ bikes: BIKES })
    }
  })
}

function renderPage() {
  return render(<MemoryRouter><OperatorRelocationsPage /></MemoryRouter>)
}

async function fillIn() {
  await screen.findByRole('option', { name: 'Library' })
  fireEvent.change(screen.getByLabelText('From'), { target: { value: 'lib' } })
  await screen.findByRole('option', { name: 'UVS-0001' })
  fireEvent.change(screen.getByLabelText('Bike'), { target: { value: 'b-1' } })
  fireEvent.change(screen.getByLabelText('To'), { target: { value: 'eng' } })
}

describe('OperatorRelocationsPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role: 'OPERATOR' })
  })

  afterEach(cleanup)

  it('sends a bike to another terminal', async () => {
    answers([])

    renderPage()
    await fillIn()
    fireEvent.click(screen.getByRole('button', { name: 'Start moving' }))

    expect(await screen.findByText('UVS-0001 is on its way to Engineering.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/bikes/b-1/relocations', {
      method: 'POST', body: JSON.stringify({ toTerminalId: 'eng' }),
    })
  })

  it('offers only the bikes that can be moved, not a reserved one', async () => {
    answers([])

    renderPage()
    await fillIn()

    const options = Array.from((screen.getByLabelText('Bike') as HTMLSelectElement).options).map((option) => option.text)
    expect(options).toEqual(['Choose a bike', 'UVS-0001', 'UVS-0003', 'UVS-0004'])
  })

  it('offers only active terminals with a free dock, other than the one the bike leaves', async () => {
    answers([])

    renderPage()
    await fillIn()

    const targets = Array.from((screen.getByLabelText('To') as HTMLSelectElement).options).map((option) => option.value)
    expect(targets).toEqual(['', 'eng'])
  })

  it('does not offer an inactive terminal as the source of a move', async () => {
    answers([])

    renderPage()
    await waitFor(() =>
      expect((screen.getByLabelText('From') as HTMLSelectElement).options).toHaveLength(4))

    const sources = Array.from((screen.getByLabelText('From') as HTMLSelectElement).options)
      .map((option) => option.value)
    expect(sources).toEqual(['', 'lib', 'eng', 'full'])
  })

  it('confirms the arrival of a bike in transit', async () => {
    answers([MOVING])

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Confirm the arrival of UVS-0002' }))

    expect(await screen.findByText('UVS-0002 arrived at Engineering.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/bikes/b-2/arrival', { method: 'PATCH' })
  })

  it('says why a move was refused and keeps the choice', async () => {
    answers([], () => Promise.reject(new Error('terminal has no free dock')))

    renderPage()
    await fillIn()
    fireEvent.click(screen.getByRole('button', { name: 'Start moving' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('terminal has no free dock')
    expect(screen.getByLabelText('Bike')).toHaveValue('b-1')
  })

  it('does not say that nothing is in transit when the list cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('backend is down'))

    renderPage()

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('backend is down'))
    expect(screen.queryByText(/no bike is in transit/i)).not.toBeInTheDocument()
  })
})
