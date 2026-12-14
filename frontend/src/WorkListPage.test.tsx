import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import WorkListPage from './WorkListPage'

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

const OPEN_TICKET = {
  id: 't-1', bikeId: 'b-1', frameNumber: 'UVS-0001', severity: 'HIGH', status: 'OPEN', deadline: '2026-12-09T18:00:00Z',
  assignedTechnicianId: 'tech-1', resolution: null,
}

function renderPage() {
  return render(
    <MemoryRouter>
      <WorkListPage />
    </MemoryRouter>,
  )
}

describe('WorkListPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'tech@uvs.example', role: 'TECHNICIAN' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('closes an assigned ticket with what was done', async () => {
    mocks.api.mockResolvedValue([OPEN_TICKET])

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /close ticket/i }))
    fireEvent.change(screen.getByLabelText(/resolution/i), { target: { value: 'replaced the brake pad' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm close/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/tickets/t-1/close', {
      method: 'PATCH',
      body: JSON.stringify({ resolution: 'replaced the brake pad' }),
    }))
    await waitFor(() => expect(mocks.api.mock.calls.filter(([p]) => p === '/api/tickets/work-list')).toHaveLength(2))
  })

  it('shows a forbidden error without claiming the list is empty', async () => {
    mocks.api.mockRejectedValue(new Error('Access Denied'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Access Denied')
    expect(screen.queryByText(/no ticket assigned/i)).not.toBeInTheDocument()
  })

  it('says so when there is no assigned ticket', async () => {
    mocks.api.mockResolvedValue([])

    renderPage()

    expect(await screen.findByText(/no ticket assigned/i)).toBeInTheDocument()
  })
})
