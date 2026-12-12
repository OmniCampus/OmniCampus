import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import OperatorTicketsPage from './OperatorTicketsPage'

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

const TICKET = {
  id: 't-1', bikeId: 'b-1', severity: 'HIGH', status: 'OPEN', deadline: '2026-12-09T18:00:00Z',
  assignedTechnicianId: null, resolution: null,
}

function renderPage() {
  return render(
    <MemoryRouter>
      <OperatorTicketsPage />
    </MemoryRouter>,
  )
}

describe('OperatorTicketsPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role: 'OPERATOR' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('opens a ticket for a bike', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/tickets' && path.startsWith('/api/tickets')
      ? Promise.resolve([]) : Promise.resolve([]))

    renderPage()
    fireEvent.change(screen.getByLabelText(/bike id/i), { target: { value: 'b-1' } })
    fireEvent.change(screen.getByLabelText(/severity/i), { target: { value: 'HIGH' } })
    fireEvent.change(screen.getByLabelText(/description/i), { target: { value: 'brake rubbing' } })
    fireEvent.click(screen.getByRole('button', { name: /open ticket/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/tickets', {
      method: 'POST',
      body: JSON.stringify({ bikeId: 'b-1', severity: 'HIGH', description: 'brake rubbing' }),
    }))
  })

  it('lists the tickets of the bike after opening one', async () => {
    mocks.api.mockImplementation((path: string, init?: RequestInit) => path === '/api/tickets' && init?.method === 'POST'
      ? Promise.resolve(TICKET)
      : path.startsWith('/api/tickets?') ? Promise.resolve([TICKET]) : Promise.resolve([]))

    renderPage()
    fireEvent.change(screen.getByLabelText(/bike id/i), { target: { value: 'b-1' } })
    fireEvent.change(screen.getByLabelText(/description/i), { target: { value: 'brake rubbing' } })
    fireEvent.click(screen.getByRole('button', { name: /open ticket/i }))

    const table = await screen.findByRole('table', { name: /tickets of this bike/i })
    expect(table).toHaveTextContent('HIGH')
    expect(table).toHaveTextContent(/open/i)
  })
})
