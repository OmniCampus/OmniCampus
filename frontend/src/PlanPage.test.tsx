import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import PlanPage from './PlanPage'

declare const process: { env: Record<string, string | undefined> }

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

const OFFERED = {
  ...WAITING, status: 'OFFERED', offeredBikeId: 'b-2', offerExpiresAt: '2026-12-11T10:00:00Z',
}

const ENDED_PLAN = {
  ...PENDING_PLAN, id: 'e-1', endDate: '2026-12-01', status: 'ACTIVE',
}

const RENEWABLE_PLAN = {
  ...PENDING_PLAN, id: 'r-1', endDate: '2026-12-14', status: 'ACTIVE',
}

const LATER_PLAN = {
  ...PENDING_PLAN, id: 'l-1', endDate: '2027-02-05', status: 'ACTIVE',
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

    expect((await screen.findAllByText(/60\.00 EUR/)).length).toBeGreaterThan(0)
    expect(screen.getAllByText(/50\.00 EUR/).length).toBeGreaterThan(0)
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

  it('pays a pending plan and shows it active', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
      ? Promise.resolve({ ...PENDING_PLAN, status: 'ACTIVE' })
      : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /pay .*60\.00/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
    expect(await screen.findByText('active')).toBeInTheDocument()
  })

  it('keeps the pay button disabled while the charge is in flight', async () => {
    let resolvePayment: (plan: unknown) => void = () => undefined
    mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
      ? new Promise((resolve) => { resolvePayment = resolve })
      : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))

    renderPage()
    const pay = await screen.findByRole('button', { name: /pay .*60\.00/i })
    fireEvent.click(pay)

    expect(pay).toBeDisabled()
    resolvePayment({ ...PENDING_PLAN, status: 'ACTIVE' })
    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
  })

  it('accepts an offered bike', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/offers/w-1/accept'
      ? Promise.resolve({ ...PENDING_PLAN, status: 'ACTIVE' })
      : path === '/api/waiting-list-requests' ? Promise.resolve([OFFERED]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /accept/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/offers/w-1/accept', { method: 'POST' }))
  })

  it('declines an offered bike', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/offers/w-1/decline'
      ? Promise.resolve(undefined)
      : path === '/api/waiting-list-requests' ? Promise.resolve([OFFERED]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /decline/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/offers/w-1/decline', { method: 'POST' }))
  })

  it('closes an active plan whose end date has passed', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans/e-1/close'
      ? Promise.resolve({ ...ENDED_PLAN, status: 'CLOSED' })
      : path === '/api/plans' ? Promise.resolve([ENDED_PLAN]) : Promise.resolve([]))

    renderPage()
    const close = await screen.findByRole('button', { name: /close the plan/i })
    expect(screen.getByText(/goes back after the operator inspects the returned bike/i)).toBeInTheDocument()
    fireEvent.click(close)

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/e-1/close', { method: 'POST' }))
  })

  it('does not offer to close a plan on the campus end date just because another timezone is already past it', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-10T16:30:00Z'))
    const originalTz = process.env.TZ
    process.env.TZ = 'Asia/Tokyo'
    try {
      mocks.api.mockImplementation((path: string) => path === '/api/plans'
        ? Promise.resolve([{ ...ENDED_PLAN, endDate: '2026-12-10' }])
        : Promise.resolve([]))

      renderPage()
      await act(async () => undefined)

      expect(screen.getByText('UVS-0001')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /close the plan/i })).not.toBeInTheDocument()
    } finally {
      process.env.TZ = originalTz
      vi.useRealTimers()
    }
  })

  it('offers to renew only a plan in its last seven days and renews it', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-10T10:00:00Z'))
    try {
      mocks.api.mockImplementation((path: string) => path === '/api/plans/r-1/renewal'
        ? Promise.resolve({ ...RENEWABLE_PLAN, endDate: '2027-01-14' })
        : path === '/api/plans' ? Promise.resolve([RENEWABLE_PLAN, LATER_PLAN]) : Promise.resolve([]))

      renderPage()
      await act(async () => undefined)

      const renew = screen.getByRole('button', { name: /renew/i })
      expect(screen.getAllByRole('button', { name: /renew/i })).toHaveLength(1)
      await act(async () => {
        fireEvent.click(renew)
      })

      expect(mocks.api).toHaveBeenCalledWith('/api/plans/r-1/renewal', { method: 'POST' })
      expect(screen.getByText(/2027-01-14/)).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('shows the error without claiming there is no plan or waiting list', async () => {
    mocks.api.mockRejectedValue(new Error('Access Denied'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Access Denied')
    expect(screen.queryByText(/you have no plan/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/not on a waiting list/i)).not.toBeInTheDocument()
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

  it('leaves the waiting list while waiting', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/waiting-list-requests'
      ? Promise.resolve([WAITING]) : path === '/api/plans' ? Promise.resolve([]) : Promise.resolve(undefined))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /leave the waiting list/i }))

    await waitFor(() => expect(mocks.api)
      .toHaveBeenCalledWith('/api/waiting-list-requests/w-1/withdraw', { method: 'POST' }))
    expect(await screen.findByText('withdrawn')).toBeInTheDocument()
    expect(screen.queryByText(/position 3/i)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /leave the waiting list/i })).not.toBeInTheDocument()
  })

  it('keeps the request when leaving the list fails', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/waiting-list-requests'
      ? Promise.resolve([WAITING]) : path === '/api/plans' ? Promise.resolve([])
        : Promise.reject(new Error('request is no longer in the waiting list')))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /leave the waiting list/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('request is no longer in the waiting list')
    expect(screen.getByText(/position 3/i)).toBeInTheDocument()
  })
})
