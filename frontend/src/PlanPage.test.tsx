import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import PlanPage from './PlanPage'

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

const PENDING_PLAN = {
  id: 'p-1', planType: 'SEMESTER', bikeId: 'b-1', frameNumber: 'UVS-0001', startDate: '2026-12-09',
  endDate: '2027-02-05', price: 60.0, depositAmount: 50.0, depositStatus: 'HELD', status: 'PENDING_PAYMENT',
}

const WAITING = {
  id: 'w-1', planType: 'MONTH', bikeType: 'CARGO_BIKE', status: 'WAITING', requestedAt: '2026-12-09T10:00:00Z',
  priorityTier: 1, position: 3, offeredBikeId: null, offerExpiresAt: null,
}

function renderPage() {
  return render(
    <MemoryRouter>
      <PlanPage />
    </MemoryRouter>,
  )
}

describe('PlanPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'rider@uvs.example', role: 'END_USER' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('shows the price and deposit of a plan that is pending payment', async () => {
    mocks.api.mockImplementation((path: string, init?: RequestInit) =>
      path === '/api/plans' && init?.method === 'POST'
        ? Promise.resolve({ outcome: 'PENDING_PAYMENT', plan: PENDING_PLAN, waitingRequest: null })
        : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(screen.getByRole('button', { name: /subscribe/i }))

    expect(await screen.findByText(/60\.00 EUR/)).toBeInTheDocument()
    expect(screen.getByText(/50\.00 EUR/)).toBeInTheDocument()
  })

  it('shows my position when the request went to the waiting list', async () => {
    mocks.api.mockImplementation((path: string, init?: RequestInit) =>
      path === '/api/plans' && init?.method === 'POST'
        ? Promise.resolve({ outcome: 'WAITING', plan: null, waitingRequest: WAITING })
        : Promise.resolve([]))

    renderPage()
    fireEvent.click(screen.getByRole('button', { name: /subscribe/i }))

    expect(await screen.findByText(/position 3/i)).toBeInTheDocument()
  })

  it('says when I have no plan or waiting list', async () => {
    mocks.api.mockResolvedValue([])

    renderPage()

    expect(await screen.findByText(/you have no plan/i)).toBeInTheDocument()
    expect(screen.getByText(/not on a waiting list/i)).toBeInTheDocument()
  })

  it('shows the server message when the subscription is rejected', async () => {
    mocks.api.mockImplementation((path: string, init?: RequestInit) =>
      path === '/api/plans' && init?.method === 'POST'
        ? Promise.reject(new Error('an active plan already exists'))
        : Promise.resolve([]))

    renderPage()
    fireEvent.click(screen.getByRole('button', { name: /subscribe/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('an active plan already exists')
  })
})
