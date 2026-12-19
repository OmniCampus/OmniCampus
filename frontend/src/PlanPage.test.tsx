import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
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
  canRenew: false,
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
  ...PENDING_PLAN, id: 'r-1', endDate: '2026-12-14', status: 'ACTIVE', canRenew: true,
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

  it('saves a card in the Payment card panel', async () => {
    mocks.api.mockImplementation((path: string, init?: RequestInit) =>
      path === '/api/me/payment-card' && init?.method === 'PUT'
        ? Promise.resolve(undefined)
        : path === '/api/plans' ? Promise.resolve([]) : Promise.resolve([]))

    renderPage()
    const panel = screen.getByRole('region', { name: /payment card/i })
    fireEvent.change(within(panel).getByLabelText(/payment card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(within(panel).getByRole('button', { name: 'Save card' }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken: 'tok_visa' }),
    }))
    expect(await screen.findByText('Payment card saved.')).toBeInTheDocument()
  })

  it('pays a pending plan through the payment dialog and shows it active', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
      ? Promise.resolve({ ...PENDING_PLAN, status: 'ACTIVE' })
      : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /pay .*60\.00/i }))

    const dialog = screen.getByRole('dialog', { name: /pay for your plan/i })
    expect(within(dialog).getByText(/Pay 60\.00 EUR and a 50\.00 EUR refundable deposit/i)).toBeInTheDocument()
    fireEvent.change(within(dialog).getByLabelText(/payment card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(within(dialog).getByRole('button', { name: /pay 60\.00 EUR and 50\.00 EUR deposit/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken: 'tok_visa' }),
    }))
    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
    expect(await screen.findByText('active')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('keeps the payment dialog button disabled while the charge is in flight', async () => {
    let resolvePayment: (plan: unknown) => void = () => undefined
    mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
      ? new Promise((resolve) => { resolvePayment = resolve })
      : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /pay .*60\.00/i }))

    const dialog = screen.getByRole('dialog', { name: /pay for your plan/i })
    fireEvent.change(within(dialog).getByLabelText(/payment card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(within(dialog).getByRole('button', { name: /pay 60\.00 EUR and 50\.00 EUR deposit/i }))

    expect(await within(dialog).findByRole('button', { name: 'Paying…' })).toBeDisabled()
    resolvePayment({ ...PENDING_PLAN, status: 'ACTIVE' })
    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
  })

  it('asks for a card before accepting an offer when none is registered', async () => {
    let cardSaved = false
    mocks.api.mockImplementation((path: string, init?: RequestInit) => {
      if (path === '/api/me/payment-card' && init?.method === 'PUT') {
        cardSaved = true
        return Promise.resolve(undefined)
      }
      if (path === '/api/offers/w-1/accept') {
        return cardSaved
          ? Promise.resolve({ ...PENDING_PLAN, status: 'PENDING_PAYMENT' })
          : Promise.reject(new Error('no payment card registered'))
      }
      return path === '/api/waiting-list-requests' ? Promise.resolve([OFFERED]) : Promise.resolve([])
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /accept/i }))

    const dialog = await screen.findByRole('dialog', { name: /payment card needed/i })
    fireEvent.change(within(dialog).getByLabelText(/payment card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(within(dialog).getByRole('button', { name: /save card and accept/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken: 'tok_visa' }),
    }))
    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/offers/w-1/accept', { method: 'POST' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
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

    const dialog = screen.getByRole('dialog', { name: /close this plan/i })
    expect(within(dialog).getByText(/cannot be undone/i)).toBeInTheDocument()
    expect(within(dialog).getByText(/starts the deposit return/i)).toBeInTheDocument()
    expect(within(dialog).getByText(/operator inspects the returned bike/i)).toBeInTheDocument()
    expect(within(dialog).getByText(/returned to you/i)).toBeInTheDocument()
    expect(mocks.api).not.toHaveBeenCalledWith('/api/plans/e-1/close', { method: 'POST' })
    fireEvent.click(within(dialog).getByRole('button', { name: /close the plan now/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/e-1/close', { method: 'POST' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('lets an active plan be closed early after confirming (US-13)', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans/l-1/close'
      ? Promise.resolve({ ...LATER_PLAN, status: 'CLOSED' })
      : path === '/api/plans' ? Promise.resolve([LATER_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /close the plan/i }))
    fireEvent.click(within(screen.getByRole('dialog', { name: /close this plan/i }))
      .getByRole('button', { name: /close the plan now/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/l-1/close', { method: 'POST' }))
    expect(await screen.findByText('closed')).toBeInTheDocument()
  })

  it('keeps the plan when the close confirmation is cancelled', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans'
      ? Promise.resolve([LATER_PLAN]) : Promise.resolve([]))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /close the plan/i }))
    const dialog = screen.getByRole('dialog', { name: /close this plan/i })
    fireEvent.click(within(dialog).getByRole('button', { name: /keep the plan/i }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(mocks.api).not.toHaveBeenCalledWith('/api/plans/l-1/close', { method: 'POST' })
    expect(screen.getByRole('button', { name: /close the plan/i })).toBeInTheDocument()
  })

  it('offers to renew only when the server says the plan is renewable, and renews it', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/plans/r-1/renewal'
      ? Promise.resolve({ ...RENEWABLE_PLAN, endDate: '2027-01-14', canRenew: false })
      : path === '/api/plans' ? Promise.resolve([RENEWABLE_PLAN, LATER_PLAN]) : Promise.resolve([]))

    renderPage()
    const renew = await screen.findByRole('button', { name: /renew/i })
    expect(screen.getAllByRole('button', { name: /renew/i })).toHaveLength(1)
    fireEvent.click(renew)

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/r-1/renewal', { method: 'POST' }))
    expect(await screen.findByText(/2027-01-14/)).toBeInTheDocument()
  })

  it('trusts the server renewal flag even when the local date is far from the end date', async () => {
    const renewableLater = { ...LATER_PLAN, canRenew: true }
    mocks.api.mockImplementation((path: string) => path === '/api/plans' ? Promise.resolve([renewableLater]) : Promise.resolve([]))

    renderPage()

    expect(await screen.findByRole('button', { name: /renew/i })).toBeInTheDocument()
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
